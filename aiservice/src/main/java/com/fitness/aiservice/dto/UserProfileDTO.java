package com.fitness.aiservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * The slice of the user profile that changes the coaching advice: bodyweight and
 * height for per-kilogram dosing, goal for the calorie direction, and the derived
 * targets so the AI does not recompute them differently from the user service.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserProfileDTO {

    private static final String NL = System.lineSeparator();

    private String id;
    private String keycloakId;
    private String firstName;
    private Integer age;
    private String gender;
    private Double weightKg;
    private Double heightCm;
    private String activityLevel;
    private String fitnessGoal;
    private NutritionTargets nutritionTargets;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class NutritionTargets {
        private Integer bmrKcal;
        private Integer tdeeKcal;
        private Integer dailyCalorieGoal;
        private Integer proteinGrams;
        private Integer carbsGrams;
        private Integer fatsGrams;
        private Integer waterMl;
        private Double bmi;
        private String bmiCategory;
    }

    /**
     * Renders the profile for the prompt. Returns an explicit "not available"
     * marker rather than an empty string, so the model is told the data is missing
     * instead of quietly assuming a default body.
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
            line(sb, "BMR", t.getBmrKcal(), "kcal/day");
            line(sb, "TDEE", t.getTdeeKcal(), "kcal/day");
            line(sb, "Daily calorie target", t.getDailyCalorieGoal(), "kcal");
            if (t.getProteinGrams() != null) {
                sb.append("- Daily macro targets: ")
                        .append(t.getProteinGrams()).append("g protein, ")
                        .append(t.getCarbsGrams()).append("g carbs, ")
                        .append(t.getFatsGrams()).append("g fat")
                        .append(NL);
            }
            if (t.getBmi() != null) {
                sb.append("- BMI: ").append(t.getBmi())
                        .append(" (").append(t.getBmiCategory()).append(")")
                        .append(NL);
            }
        }

        return sb.length() == 0
                ? "No profile on file. Give population-level guidance and say that it is not personalised."
                : sb.toString();
    }

    private void line(StringBuilder sb, String label, Object value, String unit) {
        if (value == null) {
            return;
        }
        sb.append("- ").append(label).append(": ").append(value);
        if (unit != null) {
            sb.append(' ').append(unit);
        }
        sb.append(NL);
    }
}
