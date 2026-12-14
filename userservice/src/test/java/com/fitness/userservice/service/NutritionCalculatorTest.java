package com.fitness.userservice.service;

import com.fitness.userservice.dto.Responses.NutritionTargets;
import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.Gender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

/**
 * The calculator is a pure function of {@link BodyMetrics} and a fixed clock, so these tests
 * need no Spring context and no database.
 */
class NutritionCalculatorTest {

    private static final Clock FIXED = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.now(FIXED);

    private final NutritionCalculator calculator = new NutritionCalculator(FIXED);

    private static BodyMetrics metrics(Gender gender, double weightKg, double heightCm, int age,
                                       ActivityLevel level, FitnessGoal goal) {
        return new BodyMetrics(TODAY.minusYears(age), gender, weightKg, heightCm, level, goal, null);
    }

    @Test
    @DisplayName("BMR follows Mifflin-St Jeor for men: 10*80 + 6.25*180 - 5*30 + 5 = 1780")
    void bmrForMen() {
        NutritionTargets targets = calculator.calculate(
                metrics(Gender.MALE, 80, 180, 30, ActivityLevel.SEDENTARY, FitnessGoal.MAINTENANCE));
        assertThat(targets.bmrKcal()).isEqualTo(1780);
    }

    @Test
    @DisplayName("BMR follows Mifflin-St Jeor for women: 10*65 + 6.25*165 - 5*30 - 161 = 1370")
    void bmrForWomen() {
        NutritionTargets targets = calculator.calculate(
                metrics(Gender.FEMALE, 65, 165, 30, ActivityLevel.SEDENTARY, FitnessGoal.MAINTENANCE));
        assertThat(targets.bmrKcal()).isEqualTo(1370);
    }

    @ParameterizedTest(name = "{0} x 1780 = {1}")
    @CsvSource({
            "SEDENTARY, 2136",
            "LIGHTLY_ACTIVE, 2448",
            "MODERATELY_ACTIVE, 2759",
            "VERY_ACTIVE, 3071",
            "EXTRA_ACTIVE, 3382"
    })
    @DisplayName("TDEE applies the activity multiplier")
    void tdeeAppliesActivityMultiplier(ActivityLevel level, int expectedTdee) {
        NutritionTargets targets = calculator.calculate(
                metrics(Gender.MALE, 80, 180, 30, level, FitnessGoal.MAINTENANCE));
        assertThat(targets.tdeeKcal()).isEqualTo(expectedTdee);
        assertThat(targets.dailyCalorieGoal()).isEqualTo(expectedTdee);
    }

    @Test
    @DisplayName("Weight loss subtracts 500 kcal from TDEE")
    void weightLossAppliesDeficit() {
        NutritionTargets targets = calculator.calculate(
                metrics(Gender.MALE, 80, 180, 30, ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.WEIGHT_LOSS));
        assertThat(targets.dailyCalorieGoal()).isEqualTo(2759 - 500);
    }

    @Test
    @DisplayName("A deficit never takes the target below the safe floor")
    void deficitIsClampedToSafeFloor() {
        NutritionTargets targets = calculator.calculate(
                metrics(Gender.FEMALE, 45, 150, 65, ActivityLevel.SEDENTARY, FitnessGoal.WEIGHT_LOSS));
        assertThat(targets.tdeeKcal()).isLessThan(1700);
        assertThat(targets.dailyCalorieGoal()).isEqualTo(1200);
    }

    @Test
    @DisplayName("Macros account for the full calorie target and respect the protein target")
    void macrosAddUpToCalorieTarget() {
        NutritionTargets targets = calculator.calculate(
                metrics(Gender.MALE, 80, 180, 30, ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.MUSCLE_GAIN));

        assertThat(targets.proteinGrams()).isEqualTo(160); // 2.0 g/kg
        int fromMacros = targets.proteinGrams() * 4 + targets.carbsGrams() * 4 + targets.fatsGrams() * 9;
        // Each macro is rounded to whole grams, so the sum lands within a few kcal.
        assertThat(fromMacros).isCloseTo(targets.dailyCalorieGoal(), offset(12));
    }

    @Test
    @DisplayName("Carbohydrate is floored at zero on an aggressive deficit")
    void carbsNeverNegative() {
        NutritionTargets targets = calculator.calculate(
                metrics(Gender.FEMALE, 100, 150, 60, ActivityLevel.SEDENTARY, FitnessGoal.RECOMPOSITION));
        assertThat(targets.carbsGrams()).isNotNegative();
    }

    @Test
    @DisplayName("An explicit calorie goal overrides the computed one; BMR/TDEE are still reported")
    void explicitGoalOverridesComputed() {
        BodyMetrics overridden = new BodyMetrics(TODAY.minusYears(30), Gender.MALE, 80.0, 180.0,
                ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.MAINTENANCE, 2200);

        NutritionTargets targets = calculator.calculate(overridden);

        assertThat(targets.dailyCalorieGoal()).isEqualTo(2200);
        assertThat(targets.calorieGoalOverridden()).isTrue();
        assertThat(targets.tdeeKcal()).isEqualTo(2759);
    }

    @Test
    @DisplayName("BMI and its category need only weight and height: 80 / 1.8^2 = 24.7")
    void bmiFromWeightAndHeight() {
        NutritionTargets targets = calculator.calculate(
                new BodyMetrics(null, null, 80.0, 180.0, null, null, null));
        assertThat(targets.bmi()).isEqualTo(24.7);
        assertThat(targets.bmiCategory()).isEqualTo("NORMAL");
        assertThat(targets.waterMl()).isEqualTo(2800);
    }

    @Test
    @DisplayName("An incomplete profile yields no energy targets instead of guessing")
    void incompleteProfileYieldsNoEnergyTargets() {
        NutritionTargets targets = calculator.calculate(new BodyMetrics(null, null, 80.0, null, null, null, null));
        assertThat(targets.bmrKcal()).isNull();
        assertThat(targets.tdeeKcal()).isNull();
        assertThat(targets.proteinGrams()).isNull();
    }

    @Test
    @DisplayName("A future or absent date of birth yields a null age rather than a negative one")
    void ageGuardsAgainstBadDates() {
        assertThat(calculator.calculateAge(null)).isNull();
        assertThat(calculator.calculateAge(TODAY.plusYears(1))).isNull();
        assertThat(calculator.calculateAge(TODAY.minusYears(25))).isEqualTo(25);
        // Birthday tomorrow: still 24.
        assertThat(calculator.calculateAge(TODAY.minusYears(25).plusDays(1))).isEqualTo(24);
    }
}
