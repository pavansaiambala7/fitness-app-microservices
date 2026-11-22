package com.fitness.activityservice.dto;

import com.fitness.activityservice.model.ActivityType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

@Data
public class ActivityRequest {

    @NotNull(message = "Activity type is required")
    private ActivityType type;

    @NotNull(message = "Duration is required")
    @Min(value = 1, message = "Duration must be at least 1 minute")
    @Max(value = 1440, message = "Duration cannot exceed 24 hours")
    private Integer duration;

    /** Optional. Estimated from MET x bodyweight x duration when omitted. */
    @PositiveOrZero(message = "Calories burned cannot be negative")
    @Max(value = 20000, message = "Calories burned value is not plausible")
    private Integer caloriesBurned;

    @PositiveOrZero(message = "Step count cannot be negative")
    @Max(value = 200000, message = "Step count is not plausible")
    private Integer stepsCount;

    @Min(value = 30, message = "Average heart rate must be at least 30 bpm")
    @Max(value = 230, message = "Average heart rate must be at most 230 bpm")
    private Integer averageHeartRate;

    @PositiveOrZero(message = "Distance cannot be negative")
    private Double distanceKm;

    /** Defaults to now when omitted. Must not be in the future. */
    private LocalDateTime startTime;

    private Map<String, Object> additionalMetrics;
}
