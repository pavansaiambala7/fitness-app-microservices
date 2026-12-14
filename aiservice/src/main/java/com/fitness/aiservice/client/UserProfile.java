package com.fitness.aiservice.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The parts of the user-service profile that change the coaching advice: bodyweight for
 * per-kilogram dosing, the goal for the calorie direction, and the derived targets so the
 * model never recomputes them differently from the user service.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserProfile(Integer age, String gender, Double weightKg, Double heightCm, String activityLevel,
                          String fitnessGoal, NutritionTargets nutritionTargets) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NutritionTargets(Integer bmrKcal, Integer tdeeKcal, Integer dailyCalorieGoal, Integer proteinGrams,
                                   Integer carbsGrams, Integer fatsGrams, Integer waterMl, Double bmi,
                                   String bmiCategory) {
    }

    /**
     * Renders the profile for the prompt. An explicit "not available" marker is returned
     * rather than an empty string, so the model is told the data is missing instead of
     * quietly assuming a default body.
     */
    public String toPromptSummary() {
        StringBuilder sb = new StringBuilder();
        line(sb, "Age", age, "years");
        line(sb, "Sex", gender, null);
        line(sb, "Bodyweight", weightKg, "kg");
        line(sb, "Height", heightCm, "cm");
        line(sb, "Baseline activity level", activityLevel, null);
        line(sb, "Goal", fitnessGoal, null);
        if (nutritionTargets != null) {
            NutritionTargets t = nutritionTargets;
            line(sb, "BMR", t.bmrKcal(), "kcal/day");
            line(sb, "TDEE", t.tdeeKcal(), "kcal/day");
            line(sb, "Daily calorie target", t.dailyCalorieGoal(), "kcal");
            if (t.proteinGrams() != null) {
                sb.append("- Daily macro targets: %dg protein, %dg carbs, %dg fat%n"
                        .formatted(t.proteinGrams(), t.carbsGrams(), t.fatsGrams()));
            }
            if (t.bmi() != null) {
                sb.append("- BMI: %s (%s)%n".formatted(t.bmi(), t.bmiCategory()));
            }
        }
        return sb.isEmpty() ? NO_PROFILE : sb.toString();
    }

    public static final String NO_PROFILE =
            "No profile on file. Give population-level guidance and say that it is not personalised.";

    private static void line(StringBuilder sb, String label, Object value, String unit) {
        if (value != null) {
            sb.append("- ").append(label).append(": ").append(value);
            if (unit != null) {
                sb.append(' ').append(unit);
            }
            sb.append(System.lineSeparator());
        }
    }
}
