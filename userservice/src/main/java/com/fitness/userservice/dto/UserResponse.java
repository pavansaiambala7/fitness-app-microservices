package com.fitness.userservice.dto;

import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Outbound user projection. Deliberately carries no credential material.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {
    private String id;
    private String keycloakId;
    private String email;
    private String firstName;
    private String lastName;

    private LocalDate dateOfBirth;
    private Integer age;
    private Gender gender;
    private Double weightKg;
    private Double heightCm;
    private ActivityLevel activityLevel;
    private FitnessGoal fitnessGoal;
    private Integer dailyStepGoal;

    /** Derived on read from the current body metrics — see NutritionCalculator. */
    private NutritionTargetsDTO nutritionTargets;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
