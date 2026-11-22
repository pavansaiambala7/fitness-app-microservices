package com.fitness.activityservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * Slice of the user-service profile this service needs: bodyweight for MET-based
 * calorie estimation, and the calorie goal for progress reporting.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserProfileDTO {
    private String id;
    private String keycloakId;
    private Double weightKg;
    private NutritionTargets nutritionTargets;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class NutritionTargets {
        private Integer dailyCalorieGoal;
    }

    public Integer dailyCalorieGoal() {
        return nutritionTargets != null ? nutritionTargets.getDailyCalorieGoal() : null;
    }
}
