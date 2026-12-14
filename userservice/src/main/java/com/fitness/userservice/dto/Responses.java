package com.fitness.userservice.dto;

import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import com.fitness.userservice.model.UserRole;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Outbound shapes. Records nested in one holder class because they are small, always
 * change together, and are only ever constructed by {@code UserMapper}.
 */
public final class Responses {

    private Responses() {
    }

    /**
     * The profile. Never carries the password hash: there is no field for it.
     *
     * @param profileComplete false until date of birth, sex, weight and height are set - the
     *                        dashboard uses it to send a new user to profile setup
     */
    public record UserResponse(
            String id,
            String email,
            String firstName,
            String lastName,
            UserRole role,
            boolean profileComplete,
            LocalDate dateOfBirth,
            Integer age,
            Gender gender,
            Double weightKg,
            Double heightCm,
            ActivityLevel activityLevel,
            FitnessGoal fitnessGoal,
            Integer dailyStepGoal,
            NutritionTargets nutritionTargets,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }

    /**
     * Daily energy and macro targets derived from the body metrics. Energy fields are null
     * when the profile lacks the inputs to compute them - never guessed.
     */
    public record NutritionTargets(
            Integer bmrKcal,
            Integer tdeeKcal,
            Integer dailyCalorieGoal,
            Integer proteinGrams,
            Integer carbsGrams,
            Integer fatsGrams,
            Integer waterMl,
            Double bmi,
            String bmiCategory,
            boolean calorieGoalOverridden) {
    }

    public record MeasurementResponse(
            Long id,
            Double weightKg,
            Double bodyFatPercent,
            Double waistCm,
            Instant measuredAt,
            String notes) {
    }

    /** One row of the admin user list. */
    public record UserSummary(
            String id,
            String email,
            String firstName,
            String lastName,
            FitnessGoal fitnessGoal,
            ActivityLevel activityLevel,
            long measurementCount,
            Instant createdAt) {
    }

    public record AuditEntryResponse(
            Long id,
            String userId,
            String action,
            String outcome,
            String detail,
            String requestId,
            Instant occurredAt) {
    }
}
