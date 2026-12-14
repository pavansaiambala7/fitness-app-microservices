package com.fitness.activityservice.service;

import com.fitness.activityservice.dto.ActivityFilter;
import com.fitness.activityservice.dto.Responses.ActivityResponse;
import com.fitness.activityservice.dto.Responses.ExerciseResponse;
import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.repository.ActivityRepository;
import com.fitness.activityservice.repository.ActivitySpecifications;
import com.fitness.activityservice.repository.ExerciseRepository;
import com.fitness.common.error.ResourceNotFoundException;
import com.fitness.common.web.PageResponse;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read side: listing, single lookups and the exercise catalogue. */
@Service
@Transactional(readOnly = true)
public class ActivityQueryService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "startTime");

    private final ActivityRepository activities;
    private final ExerciseRepository exercises;
    private final ActivityMapper mapper;

    public ActivityQueryService(ActivityRepository activities, ExerciseRepository exercises, ActivityMapper mapper) {
        this.activities = activities;
        this.exercises = exercises;
        this.mapper = mapper;
    }

    /**
     * A page of sessions with their sets, in a fixed number of statements however large the
     * page:
     * <ol>
     *   <li>the page of activities (SQL LIMIT/OFFSET on activity rows only),</li>
     *   <li>the total count, for the page metadata,</li>
     *   <li>one fetch-join query loading the sets and exercises for exactly those ids.</li>
     * </ol>
     * Mapping step 1's entities directly would touch each lazy {@code sets} collection: one
     * extra query per activity, then one per set for its exercise - the N+1 problem.
     */
    public PageResponse<ActivityResponse> list(String userId, ActivityFilter filter, int page, int size) {
        Page<Activity> result = activities.findAll(ActivitySpecifications.forUser(userId, filter),
                PageRequest.of(page, size, NEWEST_FIRST));
        List<String> ids = result.getContent().stream().map(Activity::getId).toList();
        if (ids.isEmpty()) {
            return PageResponse.from(result).map(mapper::toResponse);
        }

        // Same persistence context, so these are the very instances from step 1, now with
        // their collections initialised. Re-keyed by id because IN (...) does not keep order.
        Map<String, Activity> loaded = activities.findAllWithSetsByIdIn(ids).stream()
                .collect(Collectors.toMap(Activity::getId, Function.identity()));
        return PageResponse.from(result).map(activity -> mapper.toResponse(loaded.get(activity.getId())));
    }

    public ActivityResponse get(String userId, String activityId) {
        return activities.findByIdAndUserId(activityId, userId)
                .map(mapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Activity", activityId));
    }

    /**
     * The catalogue only changes with a migration, so it is cached for the life of the
     * process. {@code @Cacheable} is applied by a proxy, like {@code @Transactional}: the first
     * call runs the method and stores the result under the cache name; later calls return
     * it without touching the database.
     */
    @Cacheable("exercises")
    public List<ExerciseResponse> exerciseCatalogue() {
        return exercises.findAll(Sort.by("muscleGroup", "name")).stream().map(mapper::toResponse).toList();
    }
}
