package com.fitness.activityservice.dto;

import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.Intensity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActivityResponse {
    private String id;
    private String userId;
    private ActivityType type;
    private Integer duration;
    private Integer caloriesBurned;
    private boolean caloriesEstimated;
    private Integer stepsCount;
    private Integer averageHeartRate;
    private Double distanceKm;
    private Intensity intensity;
    private LocalDateTime startTime;
    private Map<String, Object> additionalMetrics;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
