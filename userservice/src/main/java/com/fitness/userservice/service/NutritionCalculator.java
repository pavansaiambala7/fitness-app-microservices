package com.fitness.userservice.service;

import com.fitness.userservice.dto.NutritionTargetsDTO;
import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import com.fitness.userservice.model.User;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Period;

/**
 * Derives daily energy and macronutrient targets from a user's body metrics.
 *
 * <p>Energy expenditure uses the Mifflin-St Jeor equation, which the Academy of
 * Nutrition and Dietetics recommends over Harris-Benedict for non-obese adults:
 * <pre>
 *   men:   BMR = 10*kg + 6.25*cm - 5*age + 5
 *   women: BMR = 10*kg + 6.25*cm - 5*age - 161
 * </pre>
 * TDEE is BMR scaled by the activity multiplier, then shifted by the goal delta.
 *
 * <p>Macros are allocated protein-first (g/kg bodyweight, set by the goal), then
 * fat at 25% of total energy with a 0.5 g/kg floor for hormonal health, with the
 * remainder going to carbohydrate.
 */
@Component
public class NutritionCalculator {

    private static final int KCAL_PER_GRAM_PROTEIN = 4;
    private static final int KCAL_PER_GRAM_CARB = 4;
    private static final int KCAL_PER_GRAM_FAT = 9;

    private static final double FAT_ENERGY_FRACTION = 0.25;
    private static final double MIN_FAT_GRAMS_PER_KG = 0.5;

    /** Below this the deficit stops being safe regardless of what the goal asks for. */
    private static final int MIN_SAFE_KCAL_MALE = 1500;
    private static final int MIN_SAFE_KCAL_FEMALE = 1200;

    private static final int WATER_ML_PER_KG = 35;

    public NutritionTargetsDTO calculate(User user) {
        Integer age = calculateAge(user.getDateOfBirth());
        Double weight = user.getWeightKg();
        Double height = user.getHeightCm();

        NutritionTargetsDTO.NutritionTargetsDTOBuilder builder = NutritionTargetsDTO.builder()
                .calorieGoalOverridden(user.getDailyCalorieGoal() != null);

        if (weight != null && height != null) {
            double bmi = weight / Math.pow(height / 100.0, 2);
            builder.bmi(round1(bmi)).bmiCategory(classifyBmi(bmi));
            builder.waterMl((int) Math.round(weight * WATER_ML_PER_KG / 50.0) * 50);
        }

        // BMR needs all four inputs; without them we can still return BMI and the override.
        if (weight == null || height == null || age == null || user.getGender() == null) {
            builder.dailyCalorieGoal(user.getDailyCalorieGoal());
            return builder.build();
        }

        int bmr = (int) Math.round(mifflinStJeor(weight, height, age, user.getGender()));

        ActivityLevel level = user.getActivityLevel() != null
                ? user.getActivityLevel()
                : ActivityLevel.MODERATELY_ACTIVE;
        int tdee = (int) Math.round(bmr * level.getMultiplier());

        FitnessGoal goal = user.getFitnessGoal() != null ? user.getFitnessGoal() : FitnessGoal.MAINTENANCE;
        int computedGoal = clampToSafeFloor(tdee + goal.getCalorieDelta(), user.getGender());

        // An explicit user target wins, but the derived BMR/TDEE are still reported
        // so the client can show how far the override sits from maintenance.
        int calorieGoal = user.getDailyCalorieGoal() != null ? user.getDailyCalorieGoal() : computedGoal;

        Macros macros = splitMacros(calorieGoal, weight, goal);

        return builder
                .bmrKcal(bmr)
                .tdeeKcal(tdee)
                .dailyCalorieGoal(calorieGoal)
                .proteinGrams(macros.protein())
                .carbsGrams(macros.carbs())
                .fatsGrams(macros.fats())
                .build();
    }

    private double mifflinStJeor(double weightKg, double heightCm, int age, Gender gender) {
        double base = (10 * weightKg) + (6.25 * heightCm) - (5.0 * age);
        return switch (gender) {
            case MALE -> base + 5;
            case FEMALE -> base - 161;
            // No validated sex-neutral equation exists; the midpoint keeps the
            // estimate within the error band of both variants.
            case OTHER -> base - 78;
        };
    }

    private int clampToSafeFloor(int kcal, Gender gender) {
        int floor = gender == Gender.FEMALE ? MIN_SAFE_KCAL_FEMALE : MIN_SAFE_KCAL_MALE;
        return Math.max(kcal, floor);
    }

    private Macros splitMacros(int calorieGoal, double weightKg, FitnessGoal goal) {
        int protein = (int) Math.round(weightKg * goal.getProteinGramsPerKg());

        int fatFromEnergy = (int) Math.round(calorieGoal * FAT_ENERGY_FRACTION / KCAL_PER_GRAM_FAT);
        int fatFloor = (int) Math.round(weightKg * MIN_FAT_GRAMS_PER_KG);
        int fats = Math.max(fatFromEnergy, fatFloor);

        int remaining = calorieGoal
                - (protein * KCAL_PER_GRAM_PROTEIN)
                - (fats * KCAL_PER_GRAM_FAT);

        // An aggressive deficit can leave no room for carbs once protein and fat
        // are met; floor at zero rather than reporting a negative target.
        int carbs = Math.max(0, remaining / KCAL_PER_GRAM_CARB);

        return new Macros(protein, carbs, fats);
    }

    public Integer calculateAge(LocalDate dateOfBirth) {
        if (dateOfBirth == null || !dateOfBirth.isBefore(LocalDate.now())) {
            return null;
        }
        return Period.between(dateOfBirth, LocalDate.now()).getYears();
    }

    private String classifyBmi(double bmi) {
        if (bmi < 18.5) return "UNDERWEIGHT";
        if (bmi < 25.0) return "NORMAL";
        if (bmi < 30.0) return "OVERWEIGHT";
        return "OBESE";
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private record Macros(int protein, int carbs, int fats) {
    }
}
