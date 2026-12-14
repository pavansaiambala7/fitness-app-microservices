package com.fitness.userservice.dto;

import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import com.fitness.userservice.validation.MinimumAge;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Partial update of the profile: null components are left unchanged.
 *
 * <p>A record works as a request body because Jackson binds it through its canonical
 * constructor, and Bean Validation reads constraints placed on record components.
 */
public record UpdateProfileRequest(
        @Size(max = 100, message = "{fitness.user.name.size}") String firstName,
        @Size(max = 100, message = "{fitness.user.name.size}") String lastName,
        @Past(message = "{fitness.user.dateOfBirth.past}") @MinimumAge(13) LocalDate dateOfBirth,
        Gender gender,
        @DecimalMin(value = "20.0", message = "{fitness.user.weight.min}")
        @DecimalMax(value = "400.0", message = "{fitness.user.weight.max}") Double weightKg,
        @DecimalMin(value = "80.0", message = "{fitness.user.height.min}")
        @DecimalMax(value = "260.0", message = "{fitness.user.height.max}") Double heightCm,
        ActivityLevel activityLevel,
        FitnessGoal fitnessGoal,
        @Min(value = 800, message = "{fitness.user.calorieGoal.min}")
        @Max(value = 8000, message = "{fitness.user.calorieGoal.max}") Integer dailyCalorieGoal,
        @Min(value = 1000, message = "{fitness.user.stepGoal.min}")
        @Max(value = 60000, message = "{fitness.user.stepGoal.max}") Integer dailyStepGoal) {
}
