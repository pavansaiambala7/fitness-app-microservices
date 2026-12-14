package com.fitness.activityservice.service;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.client.UserProfileClient;
import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.dto.ExerciseSetRequest;
import com.fitness.activityservice.dto.Responses.ActivityResponse;
import com.fitness.activityservice.outbox.OutboxEvent;
import com.fitness.activityservice.outbox.OutboxRepository;
import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.model.CalorieMethod;
import com.fitness.activityservice.model.Exercise;
import com.fitness.activityservice.model.ExerciseSet;
import com.fitness.activityservice.repository.ActivityRepository;
import com.fitness.activityservice.repository.ExerciseRepository;
import com.fitness.common.error.BusinessRuleException;
import com.fitness.common.error.DuplicateResourceException;
import com.fitness.common.error.ResourceNotFoundException;
import com.fitness.common.logging.LogExecutionTime;
import com.fitness.common.web.ETags;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.web.RequestContext;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Create, update and delete sessions.
 *
 * <h2>Keeping the network out of the transaction</h2>
 * Logging a session needs the user's profile (weight, age, sex) from the user service. The
 * old code fetched it inside {@code @Transactional}, so a slow user service kept a pooled
 * database connection busy for up to three seconds per request - ten such requests and the
 * pool is empty. Here the profile is fetched first, and only the database work runs in a
 * transaction, delimited programmatically with {@link TransactionTemplate}.
 *
 * <p>{@code TransactionTemplate} is the programmatic twin of {@code @Transactional}: same
 * semantics (commit on return, roll back on an unchecked exception), but the boundary is
 * visible in the code and covers exactly the lambda.
 */
@Service
@LogExecutionTime
public class ActivityService {

    private final ActivityRepository activities;
    private final ExerciseRepository exercises;
    private final UserProfileClient profiles;
    private final SessionMetricsCalculator metrics;
    private final ActivityMapper mapper;
    private final OutboxRepository outbox;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public ActivityService(ActivityRepository activities, ExerciseRepository exercises, UserProfileClient profiles,
                           SessionMetricsCalculator metrics, ActivityMapper mapper,
                           OutboxRepository outbox, ObjectMapper objectMapper, TransactionTemplate transaction,
                           Clock clock) {
        this.activities = activities;
        this.exercises = exercises;
        this.profiles = profiles;
        this.metrics = metrics;
        this.mapper = mapper;
        this.outbox = outbox;
        this.objectMapper = objectMapper;
        this.transaction = transaction;
        this.clock = clock;
    }

    public ActivityResponse track(String userId, ActivityRequest request) {
        UserProfile profile = profiles.findOrUnknown(userId); // network call: before the transaction

        return transaction.execute(status -> {
            LocalDateTime start = request.startTime() != null ? request.startTime() : LocalDateTime.now(clock);
            // Fast path for a friendly message. The unique constraint is what actually
            // guarantees no duplicate under concurrency; its violation becomes a 409 too.
            if (activities.existsByUserIdAndTypeAndStartTime(userId, request.type(), start)) {
                throw new DuplicateResourceException(
                        "An identical " + request.type() + " session is already logged at " + start);
            }

            Activity activity = new Activity(userId, request.type(), request.duration(), start);
            activity.setStepsCount(request.stepsCount());
            activity.setAverageHeartRate(request.averageHeartRate());
            activity.setDistanceKm(request.distanceKm());
            activity.setAdditionalMetrics(request.additionalMetrics());
            if (request.sets() != null) {
                activity.replaceSets(resolveSets(request.sets()));
            }
            metrics.apply(activity, request.caloriesBurned(), profile);

            Activity saved = activities.save(activity);
            // Same transaction as the activity: both rows commit, or neither does.
            // OutboxRelay publishes it to RabbitMQ afterwards.
            outbox.save(OutboxEvent.pending(saved.getId(), "ACTIVITY_LOGGED", toJson(saved),
                    MDC.get(RequestContext.MDC_REQUEST_ID), clock.instant()));
            return mapper.toResponse(saved);
        });
    }

    public ActivityResponse update(String userId, String activityId, ActivityRequest request, String ifMatch) {
        UserProfile profile = profiles.findOrUnknown(userId);

        return transaction.execute(status -> {
            Activity activity = findOwned(userId, activityId);
            ETags.checkIfMatch(ifMatch, activity.getVersion(), "Activity " + activityId);

            if (request.type() != null) activity.setType(request.type());
            if (request.duration() != null) activity.setDurationMinutes(request.duration());
            if (request.startTime() != null) activity.setStartTime(request.startTime());
            if (request.stepsCount() != null) activity.setStepsCount(request.stepsCount());
            if (request.averageHeartRate() != null) activity.setAverageHeartRate(request.averageHeartRate());
            if (request.distanceKm() != null) activity.setDistanceKm(request.distanceKm());
            if (request.additionalMetrics() != null) activity.setAdditionalMetrics(request.additionalMetrics());
            if (request.sets() != null) {
                activity.replaceSets(resolveSets(request.sets())); // old sets are deleted as orphans
            }
            checkConsistency(activity);

            // A reported figure stays reported unless replaced; an estimate is re-estimated,
            // because the duration, type or heart rate it was based on may have changed.
            Integer calories = request.caloriesBurned() != null ? request.caloriesBurned()
                    : activity.getCalorieMethod() == CalorieMethod.REPORTED ? activity.getCaloriesBurned() : null;
            metrics.apply(activity, calories, profile);

            return mapper.toResponse(activities.saveAndFlush(activity));
        });
    }

    public void delete(String userId, String activityId) {
        transaction.executeWithoutResult(status -> activities.delete(findOwned(userId, activityId)));
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Resolves exercise ids with one {@code IN} query rather than one lookup per set, and
     * reports every unknown id at once.
     */
    private List<ExerciseSet> resolveSets(List<ExerciseSetRequest> requests) {
        Set<Long> ids = requests.stream().map(ExerciseSetRequest::exerciseId).collect(Collectors.toSet());
        Map<Long, Exercise> byId = exercises.findAllById(ids).stream()
                .collect(Collectors.toMap(Exercise::getId, Function.identity()));

        Set<Long> unknown = new TreeSet<>(ids);
        unknown.removeAll(byId.keySet());
        if (!unknown.isEmpty()) {
            throw new BusinessRuleException("Unknown exercise id(s): " + unknown);
        }
        return requests.stream()
                .map(set -> new ExerciseSet(byId.get(set.exerciseId()), set.setNumber(), set.reps(),
                        set.weightKg(), set.rpe()))
                .toList();
    }

    /**
     * Request validation saw only the request. After merging it into the stored session, a
     * type change can make an existing distance or set list invalid - a 422, not a 400,
     * because the request itself was well-formed.
     */
    private static void checkConsistency(Activity activity) {
        if (activity.getDistanceKm() != null && activity.getDistanceKm() > 0 && !activity.getType().tracksDistance()) {
            throw new BusinessRuleException("A distance does not apply to " + activity.getType()
                    + "; clear distanceKm or choose another type");
        }
        if (!activity.getSets().isEmpty() && !activity.getType().tracksSets()) {
            throw new BusinessRuleException("Exercise sets do not apply to " + activity.getType());
        }
    }

    private String toJson(Activity activity) {
        try {
            return objectMapper.writeValueAsString(mapper.toMessage(activity));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Activity message is not serialisable", e);
        }
    }

    private Activity findOwned(String userId, String activityId) {
        // Scoped by owner: another user's id yields 404, revealing nothing about its existence.
        return activities.findByIdAndUserId(activityId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Activity", activityId));
    }
}
