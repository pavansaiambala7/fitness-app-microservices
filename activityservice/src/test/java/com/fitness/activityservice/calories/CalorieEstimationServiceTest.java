package com.fitness.activityservice.calories;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.CalorieMethod;
import com.fitness.activityservice.model.Intensity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

class CalorieEstimationServiceTest {

    // Built by hand in the order Spring would inject them (@Order 1, then LOWEST_PRECEDENCE).
    private final CalorieEstimationService service = new CalorieEstimationService(
            List.of(new HeartRateCalorieEstimator(), new MetCalorieEstimator()));

    private static UserProfile profile(Double kg, Integer age, String gender) {
        return new UserProfile("u", kg, age, gender, null);
    }

    private CalorieEstimate met(ActivityType type, int minutes, Double kg, Intensity intensity) {
        return service.estimate(new EstimationInput(type, minutes, intensity, null, profile(kg, null, null)));
    }

    @Test
    @DisplayName("MET equation: 9.8 x 3.5 x 80 / 200 x 30 = 412 kcal")
    void metEquation() {
        assertThat(met(ActivityType.RUNNING, 30, 80.0, Intensity.MODERATE))
                .isEqualTo(new CalorieEstimate(412, CalorieMethod.MET));
    }

    @Test
    @DisplayName("Energy scales linearly with bodyweight")
    void scalesWithBodyweight() {
        int light = met(ActivityType.CYCLING, 45, 55.0, Intensity.MODERATE).kcal();
        int heavy = met(ActivityType.CYCLING, 45, 110.0, Intensity.MODERATE).kcal();
        assertThat(heavy).isCloseTo(light * 2, offset(2));
    }

    @Test
    @DisplayName("Intensity scales the base MET")
    void intensityOrdering() {
        assertThat(met(ActivityType.CARDIO, 30, 70.0, Intensity.LOW).kcal())
                .isLessThan(met(ActivityType.CARDIO, 30, 70.0, Intensity.MODERATE).kcal())
                .isLessThan(met(ActivityType.CARDIO, 30, 70.0, Intensity.HIGH).kcal());
    }

    @Test
    @DisplayName("A missing or non-positive bodyweight falls back to the 70 kg reference")
    void referenceWeight() {
        int reference = met(ActivityType.RUNNING, 30, 70.0, Intensity.MODERATE).kcal();
        assertThat(met(ActivityType.RUNNING, 30, null, Intensity.MODERATE).kcal()).isEqualTo(reference);
        assertThat(met(ActivityType.RUNNING, 30, 0.0, Intensity.MODERATE).kcal()).isEqualTo(reference);
    }

    @Test
    @DisplayName("With heart rate, weight, age and sex the Keytel heart-rate formula is preferred")
    void heartRatePreferred() {
        // Male, 150 bpm, 80 kg, 30 y: (-55.0969 + 94.635 + 15.904 + 6.051) / 4.184 = 14.70 kcal/min
        CalorieEstimate estimate = service.estimate(new EstimationInput(ActivityType.RUNNING, 30,
                Intensity.MODERATE, 150, profile(80.0, 30, "MALE")));

        assertThat(estimate.method()).isEqualTo(CalorieMethod.HEART_RATE);
        assertThat(estimate.kcal()).isCloseTo(441, offset(1));
    }

    @ParameterizedTest(name = "HR={0}, kg={1}, age={2}, sex={3} -> MET fallback")
    @CsvSource(nullValues = "null", value = {
            "null, 80, 30, MALE",    // no heart rate
            "70, 80, 30, MALE",      // resting heart rate: outside the regression's range
            "150, null, 30, MALE",   // no weight
            "150, 80, null, MALE",   // no age
            "150, 80, 30, OTHER"     // no validated equation
    })
    @DisplayName("Missing heart-rate inputs fall back to MET")
    void fallsBackToMet(Integer hr, Double kg, Integer age, String gender) {
        CalorieEstimate estimate = service.estimate(new EstimationInput(ActivityType.RUNNING, 30,
                Intensity.MODERATE, hr, profile(kg, age, gender)));
        assertThat(estimate.method()).isEqualTo(CalorieMethod.MET);
    }

    @Test
    @DisplayName("Heart rate as a fraction of 220 - age decides intensity")
    void intensityFromHeartRate() {
        UserProfile thirty = profile(null, 30, null);   // HRmax 190
        assertThat(service.classifyIntensity(ActivityType.RUNNING, 30, 160, thirty)).isEqualTo(Intensity.HIGH);
        assertThat(service.classifyIntensity(ActivityType.RUNNING, 30, 130, thirty)).isEqualTo(Intensity.MODERATE);
        assertThat(service.classifyIntensity(ActivityType.RUNNING, 30, 100, thirty)).isEqualTo(Intensity.LOW);

        // The same 140 bpm is hard work at 60 (HRmax 160) but moderate at 20 (HRmax 200).
        assertThat(service.classifyIntensity(ActivityType.WALKING, 30, 140, profile(null, 60, null)))
                .isEqualTo(Intensity.HIGH);
        assertThat(service.classifyIntensity(ActivityType.WALKING, 30, 140, profile(null, 20, null)))
                .isEqualTo(Intensity.MODERATE);
    }

    @Test
    @DisplayName("Without heart rate, a long easy walk is not high intensity")
    void intensityWithoutHeartRate() {
        assertThat(service.classifyIntensity(ActivityType.WALKING, 120, null, UserProfile.UNKNOWN))
                .isEqualTo(Intensity.MODERATE);
        assertThat(service.classifyIntensity(ActivityType.HIIT, 25, null, UserProfile.UNKNOWN))
                .isEqualTo(Intensity.HIGH);
    }
}
