package com.fitness.activityservice.calories;

import com.fitness.activityservice.model.CalorieMethod;

public record CalorieEstimate(int kcal, CalorieMethod method) {

    public CalorieEstimate {
        if (kcal < 0) {
            throw new IllegalArgumentException("kcal must not be negative: " + kcal);
        }
    }
}
