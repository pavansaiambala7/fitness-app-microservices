package com.fitness.activityservice.service;

import com.fitness.activityservice.client.UserServiceClient;
import com.fitness.activityservice.dto.*;
import com.fitness.activityservice.exception.DuplicateActivityException;
import com.fitness.activityservice.exception.ResourceNotFoundException;
import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.model.Intensity;
import com.fitness.activityservice.repository.ActivityRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
@Slf4j
public class ActivityService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ActivityRepository activityRepository;
    private final UserServiceClient userServiceClient;
    private final CalorieCalculator calorieCalculator;
    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.exchange.name:fitness.exchange}")
    private String exchange;

    @Value("${rabbitmq.routing.key:activity.tracking}")
    private String routingKey;

    @Transactional
    public ActivityResponse trackActivity(String userId, ActivityRequest request) {
        LocalDateTime startTime = request.getStartTime() != null ? request.getStartTime() : LocalDateTime.now();
        if (startTime.isAfter(LocalDateTime.now().plusMinutes(5))) {
            throw new IllegalArgumentException("startTime cannot be in the future");
        }

        // Guards against a double-tap on the log button creating two identical sessions.
        if (activityRepository.existsByUserIdAndTypeAndStartTime(userId, request.getType(), startTime)) {
            throw new DuplicateActivityException(
                    "An identical " + request.getType() + " session is already logged at " + startTime);
        }

        Optional<UserProfileDTO> profile = userServiceClient.fetchProfile(userId);
        Double weightKg = profile.map(UserProfileDTO::getWeightKg).orElse(null);

        Intensity intensity = calorieCalculator.determineIntensity(
                request.getAverageHeartRate(), request.getDuration(), request.getType());

        boolean estimated = request.getCaloriesBurned() == null || request.getCaloriesBurned() <= 0;
        int calories = estimated
                ? calorieCalculator.estimateCalories(request.getType(), request.getDuration(), weightKg, intensity)
                : request.getCaloriesBurned();

        if (estimated && weightKg == null) {
            log.debug("Estimated calories for user {} using default bodyweight - profile unavailable", userId);
        }

        Activity activity = Activity.builder()
                .userId(userId)
                .type(request.getType())
                .duration(request.getDuration())
                .caloriesBurned(calories)
                .caloriesEstimated(estimated)
                .stepsCount(request.getStepsCount())
                .averageHeartRate(request.getAverageHeartRate())
                .distanceKm(request.getDistanceKm())
                .intensity(intensity)
                .startTime(startTime)
                .additionalMetrics(request.getAdditionalMetrics())
                .build();

        Activity saved = activityRepository.save(activity);
        publishForAiProcessing(saved);
        return toResponse(saved);
    }

    /**
     * Publishing must never fail the write - the activity is already committed and
     * the AI recommendation is a non-critical enrichment.
     */
    private void publishForAiProcessing(Activity activity) {
        try {
            rabbitTemplate.convertAndSend(exchange, routingKey, toResponse(activity));
        } catch (Exception e) {
            log.warn("Could not publish activity {} for AI processing: {}", activity.getId(), e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Page<ActivityResponse> getUserActivities(String userId, int page, int size) {
        int cappedSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return activityRepository
                .findByUserIdOrderByStartTimeDesc(userId, PageRequest.of(Math.max(page, 0), cappedSize))
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ActivityResponse getActivityById(String userId, String activityId) {
        // Scoped by userId so one user cannot read another's session by guessing an id.
        return activityRepository.findByIdAndUserId(activityId, userId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Activity not found: " + activityId));
    }

    @Transactional(readOnly = true)
    public ActivityStatsDTO getLiveStats(String userId) {
        long totalWorkouts = nullSafe(activityRepository.countByUser(userId));
        long totalCalories = nullSafe(activityRepository.sumCaloriesBurned(userId));
        long totalDuration = nullSafe(activityRepository.sumDurationMinutes(userId));

        LocalDate today = LocalDate.now();
        LocalDateTime startOfToday = today.atStartOfDay();
        LocalDateTime startOfTomorrow = startOfToday.plusDays(1);
        LocalDateTime startOfWeek = today.minusDays(6).atStartOfDay();

        long caloriesToday = nullSafe(
                activityRepository.sumCaloriesBurnedBetween(userId, startOfToday, startOfTomorrow));
        long caloriesThisWeek = nullSafe(
                activityRepository.sumCaloriesBurnedBetween(userId, startOfWeek, startOfTomorrow));
        long stepsToday = nullSafe(activityRepository.sumStepsBetween(userId, startOfToday, startOfTomorrow));

        List<LocalDate> trainingDays = activityRepository.findDistinctTrainingDays(userId);
        StreakResult streak = calculateStreaks(trainingDays, today);

        Integer calorieGoal = userServiceClient.fetchProfile(userId)
                .map(UserProfileDTO::dailyCalorieGoal)
                .orElse(null);

        return ActivityStatsDTO.builder()
                .totalWorkouts(totalWorkouts)
                .totalCaloriesBurned(totalCalories)
                .totalDurationMinutes(totalDuration)
                .activeStreakDays(streak.current())
                .longestStreakDays(streak.longest())
                .averageCaloriesPerSession(average(totalCalories, totalWorkouts))
                .averageDurationMinutes(average(totalDuration, totalWorkouts))
                .caloriesBurnedToday(caloriesToday)
                .caloriesBurnedThisWeek(caloriesThisWeek)
                .stepsToday(stepsToday)
                .dailyCalorieGoal(calorieGoal)
                .dailyGoalProgress(calorieGoal != null && calorieGoal > 0
                        ? round2((double) caloriesToday / calorieGoal)
                        : null)
                .breakdownByType(buildTypeBreakdown(userId))
                .caloriesByDayLast7Days(buildDailySeries(userId, today))
                .lastRefreshedTimestamp(System.currentTimeMillis())
                .build();
    }

    /**
     * Walks the distinct training days newest-first.
     *
     * <p>The current streak is allowed to start at yesterday as well as today -
     * otherwise a user's streak would appear broken every morning until they
     * trained again.
     */
    StreakResult calculateStreaks(List<LocalDate> trainingDays, LocalDate today) {
        if (trainingDays == null || trainingDays.isEmpty()) {
            return new StreakResult(0, 0);
        }

        // Normalise: the JPQL ordering is dialect-dependent for CAST-ed dates, so
        // sort here rather than trusting the query to come back descending.
        List<LocalDate> days = new ArrayList<>(new TreeSet<>(trainingDays));
        Collections.reverse(days);

        int current = 0;
        LocalDate mostRecent = days.get(0);
        if (mostRecent.equals(today) || mostRecent.equals(today.minusDays(1))) {
            current = 1;
            LocalDate cursor = mostRecent;
            for (int i = 1; i < days.size(); i++) {
                if (days.get(i).equals(cursor.minusDays(1))) {
                    current++;
                    cursor = days.get(i);
                } else {
                    break;
                }
            }
        }

        int longest = 1;
        int run = 1;
        for (int i = 1; i < days.size(); i++) {
            if (days.get(i).equals(days.get(i - 1).minusDays(1))) {
                run++;
            } else {
                run = 1;
            }
            longest = Math.max(longest, run);
        }

        return new StreakResult(current, Math.max(longest, current));
    }

    private List<TypeBreakdownDTO> buildTypeBreakdown(String userId) {
        List<TypeBreakdownDTO> breakdown = new ArrayList<>();
        for (Object[] row : activityRepository.aggregateByType(userId)) {
            breakdown.add(TypeBreakdownDTO.builder()
                    .type(String.valueOf(row[0]))
                    .sessions(((Number) row[1]).longValue())
                    .totalCalories(((Number) row[2]).longValue())
                    .totalMinutes(((Number) row[3]).longValue())
                    .build());
        }
        return breakdown;
    }

    /** Seven entries, oldest first, zero-filled so the client can chart it directly. */
    private Map<String, Long> buildDailySeries(String userId, LocalDate today) {
        List<Activity> window = activityRepository.findByUserIdAndStartTimeBetweenOrderByStartTimeDesc(
                userId, today.minusDays(6).atStartOfDay(), today.plusDays(1).atStartOfDay());

        Map<LocalDate, Long> byDay = new HashMap<>();
        for (Activity activity : window) {
            byDay.merge(activity.getStartTime().toLocalDate(),
                    activity.getCaloriesBurned() != null ? activity.getCaloriesBurned().longValue() : 0L,
                    Long::sum);
        }

        Map<String, Long> series = new LinkedHashMap<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            series.put(day.format(DateTimeFormatter.ISO_LOCAL_DATE), byDay.getOrDefault(day, 0L));
        }
        return series;
    }

    private ActivityResponse toResponse(Activity activity) {
        return ActivityResponse.builder()
                .id(activity.getId())
                .userId(activity.getUserId())
                .type(activity.getType())
                .duration(activity.getDuration())
                .caloriesBurned(activity.getCaloriesBurned())
                .caloriesEstimated(activity.isCaloriesEstimated())
                .stepsCount(activity.getStepsCount())
                .averageHeartRate(activity.getAverageHeartRate())
                .distanceKm(activity.getDistanceKm())
                .intensity(activity.getIntensity())
                .startTime(activity.getStartTime())
                .additionalMetrics(activity.getAdditionalMetrics())
                .createdAt(activity.getCreatedAt())
                .updatedAt(activity.getUpdatedAt())
                .build();
    }

    private static long nullSafe(Long value) {
        return value != null ? value : 0L;
    }

    private static Double average(long total, long count) {
        return count > 0 ? Math.round((double) total / count * 10.0) / 10.0 : 0.0;
    }

    private static Double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    record StreakResult(int current, int longest) {
    }
}
