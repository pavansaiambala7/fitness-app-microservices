package com.fitness.userservice.service;

import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import com.fitness.userservice.model.User;

import java.time.LocalDate;

/**
 * The inputs to the nutrition calculation, decoupled from the JPA entity so the
 * calculator is a pure function that can be tested without a database or a session.
 */
public record BodyMetrics(
        LocalDate dateOfBirth,
        Gender gender,
        Double weightKg,
        Double heightCm,
        ActivityLevel activityLevel,
        FitnessGoal fitnessGoal,
        Integer calorieGoalOverride) {

    public static BodyMetrics of(User user) {
        return new BodyMetrics(user.getDateOfBirth(), user.getGender(), user.getWeightKg(), user.getHeightCm(),
                user.getActivityLevel(), user.getFitnessGoal(), user.getDailyCalorieGoal());
    }

    public boolean hasWeightAndHeight() {
        return weightKg != null && heightCm != null;
    }
}
