package com.fitness.activityservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The slice of the user-service profile this service uses: bodyweight, age and sex for
 * calorie estimation, and the calorie goal for progress reporting. Unknown JSON properties
 * are ignored, so the user service can grow its response without breaking this client.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserProfile(String id, Double weightKg, Integer age, String gender, NutritionTargets nutritionTargets) {

    /** Stand-in when the profile cannot be fetched: every estimator then uses its defaults. */
    public static final UserProfile UNKNOWN = new UserProfile(null, null, null, null, null);

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NutritionTargets(Integer dailyCalorieGoal) {
    }

    public Integer dailyCalorieGoal() {
        return nutritionTargets != null ? nutritionTargets.dailyCalorieGoal() : null;
    }
}
