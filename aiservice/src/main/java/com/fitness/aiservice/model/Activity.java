package com.fitness.aiservice.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Inbound view of an activity as published by the activity service.
 * Unknown properties are ignored so the producer can add fields without
 * breaking this consumer.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class Activity {
    private String id;
    private String userId;
    private String type;
    private Integer duration;
    private Integer caloriesBurned;
    private Boolean caloriesEstimated;
    private Integer stepsCount;
    private Integer averageHeartRate;
    private Double distanceKm;
    private String intensity;
    private LocalDateTime startTime;
    private Map<String, Object> additionalMetrics;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public int durationOrDefault() {
        return duration != null && duration > 0 ? duration : 30;
    }

    public int caloriesOrDefault() {
        return caloriesBurned != null && caloriesBurned > 0 ? caloriesBurned : 300;
    }

    public String typeOrDefault() {
        return type != null && !type.isBlank() ? type : "GENERAL_WORKOUT";
    }
}
