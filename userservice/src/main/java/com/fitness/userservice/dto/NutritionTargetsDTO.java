package com.fitness.userservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Daily energy and macronutrient targets derived from the user's body metrics.
 * All values are null when the profile lacks the metrics needed to compute them.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NutritionTargetsDTO {
    /** Basal Metabolic Rate, kcal/day (Mifflin-St Jeor). */
    private Integer bmrKcal;
    /** Total Daily Energy Expenditure = BMR x activity multiplier, kcal/day. */
    private Integer tdeeKcal;
    /** TDEE adjusted for the user's goal, kcal/day. */
    private Integer dailyCalorieGoal;

    private Integer proteinGrams;
    private Integer carbsGrams;
    private Integer fatsGrams;

    /** Target daily fluid intake in millilitres, before exercise replacement. */
    private Integer waterMl;

    private Double bmi;
    private String bmiCategory;

    /** True when the target was supplied by the user rather than computed. */
    private boolean calorieGoalOverridden;
}
