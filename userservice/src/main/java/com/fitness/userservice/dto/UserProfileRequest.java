package com.fitness.userservice.dto;

import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Past;
import lombok.Data;

import java.time.LocalDate;

/**
 * Partial update of the body-metric profile. Null fields are left unchanged.
 */
@Data
public class UserProfileRequest {
    private String firstName;
    private String lastName;

    @Past(message = "Date of birth must be in the past")
    private LocalDate dateOfBirth;

    private Gender gender;

    @DecimalMin(value = "20.0", message = "Weight must be at least 20 kg")
    @DecimalMax(value = "400.0", message = "Weight must be at most 400 kg")
    private Double weightKg;

    @DecimalMin(value = "80.0", message = "Height must be at least 80 cm")
    @DecimalMax(value = "260.0", message = "Height must be at most 260 cm")
    private Double heightCm;

    private ActivityLevel activityLevel;
    private FitnessGoal fitnessGoal;

    @Min(value = 800, message = "A daily calorie goal below 800 kcal is unsafe")
    @Max(value = 8000, message = "Daily calorie goal must be at most 8000 kcal")
    private Integer dailyCalorieGoal;

    @Min(value = 1000, message = "Daily step goal must be at least 1000")
    @Max(value = 60000, message = "Daily step goal must be at most 60000")
    private Integer dailyStepGoal;
}
