package com.fitness.userservice.service;

import com.fitness.userservice.dto.NutritionTargetsDTO;
import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import com.fitness.userservice.model.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class NutritionCalculatorTest {

    private final NutritionCalculator calculator = new NutritionCalculator();

    private User user(Gender gender, double weightKg, double heightCm, int age,
                      ActivityLevel level, FitnessGoal goal) {
        return User.builder()
                .email("a@b.c")
                .gender(gender)
                .weightKg(weightKg)
                .heightCm(heightCm)
                .dateOfBirth(LocalDate.now().minusYears(age))
                .activityLevel(level)
                .fitnessGoal(goal)
                .build();
    }

    @Test
    @DisplayName("BMR follows Mifflin-St Jeor for men")
    void bmrForMen() {
        // 10*80 + 6.25*180 - 5*30 + 5 = 800 + 1125 - 150 + 5 = 1780
        NutritionTargetsDTO targets = calculator.calculate(
                user(Gender.MALE, 80, 180, 30, ActivityLevel.SEDENTARY, FitnessGoal.MAINTENANCE));

        assertThat(targets.getBmrKcal()).isEqualTo(1780);
    }

    @Test
    @DisplayName("BMR follows Mifflin-St Jeor for women")
    void bmrForWomen() {
        // 10*65 + 6.25*165 - 5*30 - 161 = 650 + 1031.25 - 150 - 161 = 1370.25 -> 1370
        NutritionTargetsDTO targets = calculator.calculate(
                user(Gender.FEMALE, 65, 165, 30, ActivityLevel.SEDENTARY, FitnessGoal.MAINTENANCE));

        assertThat(targets.getBmrKcal()).isEqualTo(1370);
    }

    @Test
    @DisplayName("TDEE applies the activity multiplier")
    void tdeeAppliesActivityMultiplier() {
        NutritionTargetsDTO targets = calculator.calculate(
                user(Gender.MALE, 80, 180, 30, ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.MAINTENANCE));

        // 1780 * 1.55 = 2759
        assertThat(targets.getTdeeKcal()).isEqualTo(2759);
        assertThat(targets.getDailyCalorieGoal()).isEqualTo(2759);
    }

    @Test
    @DisplayName("Weight loss subtracts 500 kcal from TDEE")
    void weightLossAppliesDeficit() {
        NutritionTargetsDTO targets = calculator.calculate(
                user(Gender.MALE, 80, 180, 30, ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.WEIGHT_LOSS));

        assertThat(targets.getDailyCalorieGoal()).isEqualTo(2759 - 500);
    }

    @Test
    @DisplayName("A deficit never takes the target below the safe floor")
    void deficitIsClampedToSafeFloor() {
        // Small, sedentary woman on a deficit: raw maths lands under 1200 kcal.
        NutritionTargetsDTO targets = calculator.calculate(
                user(Gender.FEMALE, 45, 150, 65, ActivityLevel.SEDENTARY, FitnessGoal.WEIGHT_LOSS));

        assertThat(targets.getTdeeKcal()).isLessThan(1700);
        assertThat(targets.getDailyCalorieGoal()).isEqualTo(1200);
    }

    @Test
    @DisplayName("Macros account for the full calorie target and respect the protein target")
    void macrosAddUpToCalorieTarget() {
        NutritionTargetsDTO targets = calculator.calculate(
                user(Gender.MALE, 80, 180, 30, ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.MUSCLE_GAIN));

        // MUSCLE_GAIN targets 2.0 g/kg.
        assertThat(targets.getProteinGrams()).isEqualTo(160);

        int fromMacros = targets.getProteinGrams() * 4
                + targets.getCarbsGrams() * 4
                + targets.getFatsGrams() * 9;

        // Integer rounding on each macro means this lands within a few kcal, not exactly.
        assertThat(fromMacros).isCloseTo(targets.getDailyCalorieGoal(),
                org.assertj.core.data.Offset.offset(12));
    }

    @Test
    @DisplayName("Carbohydrate is floored at zero rather than going negative on an aggressive deficit")
    void carbsNeverNegative() {
        NutritionTargetsDTO targets = calculator.calculate(
                user(Gender.FEMALE, 100, 150, 60, ActivityLevel.SEDENTARY, FitnessGoal.RECOMPOSITION));

        assertThat(targets.getCarbsGrams()).isNotNegative();
    }

    @Test
    @DisplayName("An explicit calorie goal overrides the computed one but BMR/TDEE are still reported")
    void explicitGoalOverridesComputed() {
        User u = user(Gender.MALE, 80, 180, 30, ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.MAINTENANCE);
        u.setDailyCalorieGoal(2200);

        NutritionTargetsDTO targets = calculator.calculate(u);

        assertThat(targets.getDailyCalorieGoal()).isEqualTo(2200);
        assertThat(targets.isCalorieGoalOverridden()).isTrue();
        assertThat(targets.getTdeeKcal()).isEqualTo(2759);
    }

    @Test
    @DisplayName("BMI and its category are computed from weight and height alone")
    void bmiFromWeightAndHeight() {
        User u = User.builder().email("a@b.c").weightKg(80.0).heightCm(180.0).build();

        NutritionTargetsDTO targets = calculator.calculate(u);

        // 80 / 1.8^2 = 24.69
        assertThat(targets.getBmi()).isEqualTo(24.7);
        assertThat(targets.getBmiCategory()).isEqualTo("NORMAL");
    }

    @Test
    @DisplayName("An incomplete profile yields no energy targets instead of guessing")
    void incompleteProfileYieldsNoEnergyTargets() {
        User u = User.builder().email("a@b.c").weightKg(80.0).build();

        NutritionTargetsDTO targets = calculator.calculate(u);

        assertThat(targets.getBmrKcal()).isNull();
        assertThat(targets.getTdeeKcal()).isNull();
        assertThat(targets.getProteinGrams()).isNull();
    }

    @Test
    @DisplayName("A future or absent date of birth yields a null age rather than a negative one")
    void ageGuardsAgainstBadDates() {
        assertThat(calculator.calculateAge(null)).isNull();
        assertThat(calculator.calculateAge(LocalDate.now().plusYears(1))).isNull();
        assertThat(calculator.calculateAge(LocalDate.now().minusYears(25))).isEqualTo(25);
    }
}
