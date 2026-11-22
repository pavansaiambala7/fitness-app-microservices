package com.fitness.activityservice.service;

import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.Intensity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CalorieCalculatorTest {

    private final CalorieCalculator calculator = new CalorieCalculator();

    @Test
    @DisplayName("MET equation: kcal = MET x 3.5 x kg / 200 x minutes")
    void metEquation() {
        // RUNNING is 9.8 MET; at MODERATE the multiplier is 1.0.
        // 9.8 * 3.5 * 80 / 200 = 13.72 kcal/min; over 30 min = 411.6 -> 412
        int kcal = calculator.estimateCalories(ActivityType.RUNNING, 30, 80.0, Intensity.MODERATE);

        assertThat(kcal).isEqualTo(412);
    }

    @Test
    @DisplayName("Energy expenditure scales linearly with bodyweight")
    void scalesWithBodyweight() {
        int light = calculator.estimateCalories(ActivityType.CYCLING, 45, 55.0, Intensity.MODERATE);
        int heavy = calculator.estimateCalories(ActivityType.CYCLING, 45, 110.0, Intensity.MODERATE);

        assertThat(heavy).isCloseTo(light * 2, org.assertj.core.data.Offset.offset(2));
    }

    @Test
    @DisplayName("Intensity scales the base MET")
    void intensityScalesMet() {
        int low = calculator.estimateCalories(ActivityType.CARDIO, 30, 70.0, Intensity.LOW);
        int moderate = calculator.estimateCalories(ActivityType.CARDIO, 30, 70.0, Intensity.MODERATE);
        int high = calculator.estimateCalories(ActivityType.CARDIO, 30, 70.0, Intensity.HIGH);

        assertThat(low).isLessThan(moderate);
        assertThat(moderate).isLessThan(high);
    }

    @Test
    @DisplayName("A missing bodyweight falls back to the reference 70 kg rather than failing")
    void missingWeightUsesReference() {
        int withNull = calculator.estimateCalories(ActivityType.RUNNING, 30, null, Intensity.MODERATE);
        int with70 = calculator.estimateCalories(ActivityType.RUNNING, 30, 70.0, Intensity.MODERATE);

        assertThat(withNull).isEqualTo(with70);
    }

    @Test
    @DisplayName("A zero or negative bodyweight is treated as missing, not used")
    void nonPositiveWeightUsesReference() {
        int withZero = calculator.estimateCalories(ActivityType.RUNNING, 30, 0.0, Intensity.MODERATE);

        assertThat(withZero).isEqualTo(
                calculator.estimateCalories(ActivityType.RUNNING, 30, 70.0, Intensity.MODERATE));
    }

    @Test
    @DisplayName("A lower-MET activity burns less than a higher-MET one for the same session")
    void metOrderingHolds() {
        int yoga = calculator.estimateCalories(ActivityType.YOGA, 60, 75.0, Intensity.MODERATE);
        int hiit = calculator.estimateCalories(ActivityType.HIIT, 60, 75.0, Intensity.MODERATE);

        assertThat(yoga).isLessThan(hiit);
    }

    @Test
    @DisplayName("Heart rate determines intensity when it is available")
    void heartRateDrivesIntensity() {
        // Age-predicted HRmax at 30 is 190 bpm.
        assertThat(calculator.determineIntensity(160, 30, ActivityType.RUNNING)).isEqualTo(Intensity.HIGH);
        assertThat(calculator.determineIntensity(130, 30, ActivityType.RUNNING)).isEqualTo(Intensity.MODERATE);
        assertThat(calculator.determineIntensity(100, 30, ActivityType.RUNNING)).isEqualTo(Intensity.LOW);
    }

    @Test
    @DisplayName("Heart rate wins over duration: a long easy session is not high intensity")
    void heartRateBeatsDuration() {
        // The old rule was `duration > 45 ? HIGH : ...`, which called a two-hour
        // stroll high intensity purely because it was long.
        Intensity intensity = calculator.determineIntensity(95, 120, ActivityType.WALKING);

        assertThat(intensity).isEqualTo(Intensity.LOW);
    }

    @Test
    @DisplayName("Without heart rate, intensity comes from the activity's own demand profile")
    void withoutHeartRateUsesActivityProfile() {
        // A 90-minute walk is not high intensity regardless of length.
        assertThat(calculator.determineIntensity(null, 90, ActivityType.WALKING))
                .isIn(Intensity.LOW, Intensity.MODERATE);

        // A 25-minute HIIT session is.
        assertThat(calculator.determineIntensity(null, 25, ActivityType.HIIT)).isEqualTo(Intensity.HIGH);
    }

    @Test
    @DisplayName("A zero heart rate is treated as absent rather than as a real reading")
    void zeroHeartRateTreatedAsAbsent() {
        assertThat(calculator.determineIntensity(0, 25, ActivityType.HIIT)).isEqualTo(Intensity.HIGH);
    }
}
