package com.fitness.userservice.service;

import com.fitness.userservice.dto.Responses.NutritionTargets;
import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;

/**
 * Derives daily energy and macronutrient targets from body metrics.
 *
 * <p>Energy expenditure uses the Mifflin-St Jeor equation, recommended by the Academy of
 * Nutrition and Dietetics over Harris-Benedict for non-obese adults:
 * <pre>
 *   men:   BMR = 10*kg + 6.25*cm - 5*age + 5
 *   women: BMR = 10*kg + 6.25*cm - 5*age - 161
 * </pre>
 * TDEE is BMR scaled by the activity multiplier, then shifted by the goal delta and clamped
 * to a safe floor. Macros are allocated protein-first (g/kg, set by the goal), then fat at
 * 25% of energy with a 0.5 g/kg floor, with the remainder going to carbohydrate.
 *
 * <p>Stateless and thread-safe: a singleton bean called concurrently by every request thread.
 */
@Component
public class NutritionCalculator {

    private static final int KCAL_PER_GRAM_PROTEIN = 4;
    private static final int KCAL_PER_GRAM_CARB = 4;
    private static final int KCAL_PER_GRAM_FAT = 9;

    private static final double FAT_ENERGY_FRACTION = 0.25;
    private static final double MIN_FAT_GRAMS_PER_KG = 0.5;

    /** Below this a deficit stops being safe whatever the goal asks for. */
    private static final int MIN_SAFE_KCAL_MALE = 1500;
    private static final int MIN_SAFE_KCAL_FEMALE = 1200;

    private static final int WATER_ML_PER_KG = 35;

    private final Clock clock;

    public NutritionCalculator(Clock clock) {
        this.clock = clock;
    }

    public NutritionTargets calculate(BodyMetrics metrics) {
        Integer age = calculateAge(metrics.dateOfBirth());
        Double weight = metrics.weightKg();
        Double height = metrics.heightCm();
        boolean overridden = metrics.calorieGoalOverride() != null;

        Double bmi = null;
        String bmiCategory = null;
        Integer waterMl = null;
        if (metrics.hasWeightAndHeight()) {
            double raw = weight / Math.pow(height / 100.0, 2);
            bmi = round1(raw);
            bmiCategory = classifyBmi(raw);
            waterMl = (int) Math.round(weight * WATER_ML_PER_KG / 50.0) * 50;
        }

        // BMR needs all four inputs; without them BMI and the override are still reported.
        if (weight == null || height == null || age == null || metrics.gender() == null) {
            return new NutritionTargets(null, null, metrics.calorieGoalOverride(), null, null, null,
                    waterMl, bmi, bmiCategory, overridden);
        }

        int bmr = (int) Math.round(mifflinStJeor(weight, height, age, metrics.gender()));
        ActivityLevel level = metrics.activityLevel() != null ? metrics.activityLevel() : ActivityLevel.MODERATELY_ACTIVE;
        int tdee = (int) Math.round(bmr * level.getMultiplier());

        FitnessGoal goal = metrics.fitnessGoal() != null ? metrics.fitnessGoal() : FitnessGoal.MAINTENANCE;
        int computedGoal = clampToSafeFloor(tdee + goal.getCalorieDelta(), metrics.gender());
        // An explicit target wins, but BMR/TDEE are still reported so the client can show
        // how far the override sits from maintenance.
        int calorieGoal = overridden ? metrics.calorieGoalOverride() : computedGoal;

        Macros macros = splitMacros(calorieGoal, weight, goal);
        return new NutritionTargets(bmr, tdee, calorieGoal, macros.protein(), macros.carbs(), macros.fats(),
                waterMl, bmi, bmiCategory, overridden);
    }

    /** Null for a missing or not-yet-past date: an unknown age, never a negative one. */
    public Integer calculateAge(LocalDate dateOfBirth) {
        LocalDate today = LocalDate.now(clock);
        if (dateOfBirth == null || !dateOfBirth.isBefore(today)) {
            return null;
        }
        return Period.between(dateOfBirth, today).getYears();
    }

    private static double mifflinStJeor(double weightKg, double heightCm, int age, Gender gender) {
        double base = (10 * weightKg) + (6.25 * heightCm) - (5.0 * age);
        // A switch expression over an enum is exhaustive: add a Gender and this stops compiling.
        return switch (gender) {
            case MALE -> base + 5;
            case FEMALE -> base - 161;
            // No validated sex-neutral equation exists; the midpoint stays within the error
            // band of both variants.
            case OTHER -> base - 78;
        };
    }

    private static int clampToSafeFloor(int kcal, Gender gender) {
        int floor = gender == Gender.FEMALE ? MIN_SAFE_KCAL_FEMALE : MIN_SAFE_KCAL_MALE;
        return Math.max(kcal, floor);
    }

    private static Macros splitMacros(int calorieGoal, double weightKg, FitnessGoal goal) {
        int protein = (int) Math.round(weightKg * goal.getProteinGramsPerKg());

        int fatFromEnergy = (int) Math.round(calorieGoal * FAT_ENERGY_FRACTION / KCAL_PER_GRAM_FAT);
        int fatFloor = (int) Math.round(weightKg * MIN_FAT_GRAMS_PER_KG);
        int fats = Math.max(fatFromEnergy, fatFloor);

        int remaining = calorieGoal - (protein * KCAL_PER_GRAM_PROTEIN) - (fats * KCAL_PER_GRAM_FAT);
        // An aggressive deficit can leave no room for carbs once protein and fat are met.
        int carbs = Math.max(0, remaining / KCAL_PER_GRAM_CARB);
        return new Macros(protein, carbs, fats);
    }

    private static String classifyBmi(double bmi) {
        if (bmi < 18.5) return "UNDERWEIGHT";
        if (bmi < 25.0) return "NORMAL";
        if (bmi < 30.0) return "OVERWEIGHT";
        return "OBESE";
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private record Macros(int protein, int carbs, int fats) {
    }
}
