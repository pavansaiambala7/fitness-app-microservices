package com.fitness.activityservice.dto;

import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.validation.ConsistentActivity;
import com.fitness.activityservice.validation.NotInFuture;
import com.fitness.activityservice.validation.OnCreate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Body of both POST (create) and PUT (partial update).
 *
 * <p>The only difference between the two is which fields are mandatory, expressed with
 * validation groups: {@code @NotNull(groups = OnCreate.class)} applies when the controller
 * validates with {@code @Validated(OnCreate.class)} and is skipped for {@code OnUpdate}.
 * Every other constraint is in the default group and applies to both.
 *
 * <p>{@code List<@Valid ExerciseSetRequest>} - an annotation on the type argument - cascades
 * validation into every element of the list.
 */
@ConsistentActivity
public record ActivityRequest(
        @NotNull(groups = OnCreate.class, message = "Activity type is required") ActivityType type,
        @NotNull(groups = OnCreate.class, message = "Duration is required")
        @Min(value = 1, message = "Duration must be at least 1 minute")
        @Max(value = 1440, message = "Duration cannot exceed 24 hours") Integer duration,
        @PositiveOrZero(message = "Calories burned cannot be negative")
        @Max(value = 20000, message = "Calories burned value is not plausible") Integer caloriesBurned,
        @PositiveOrZero(message = "Step count cannot be negative")
        @Max(value = 200000, message = "Step count is not plausible") Integer stepsCount,
        @Min(value = 30, message = "Average heart rate must be at least 30 bpm")
        @Max(value = 230, message = "Average heart rate must be at most 230 bpm") Integer averageHeartRate,
        @PositiveOrZero(message = "Distance cannot be negative")
        @Max(value = 1000, message = "Distance is not plausible") Double distanceKm,
        @NotInFuture LocalDateTime startTime,
        Map<String, Object> additionalMetrics,
        @Size(max = 60, message = "At most 60 sets per session") List<@Valid ExerciseSetRequest> sets) {
}
