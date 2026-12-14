package com.fitness.activityservice.calories;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.model.CalorieMethod;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Heart-rate based estimate (Keytel et al., 2005, <i>Journal of Sports Sciences</i>):
 * <pre>
 *   men:   kcal/min = (-55.0969 + 0.6309*HR + 0.1988*kg + 0.2017*age) / 4.184
 *   women: kcal/min = (-20.4022 + 0.4472*HR - 0.1263*kg + 0.074*age)  / 4.184
 * </pre>
 * It reflects how hard this person actually worked, so it is preferred over MET whenever
 * its inputs exist ({@code @Order(1)}). The regression was fitted on exercising heart
 * rates, so it is not applied below 90 bpm, where it underestimates badly.
 */
@Component
@Order(1)
public final class HeartRateCalorieEstimator implements CalorieEstimator {

    static final int MIN_EXERCISE_HEART_RATE = 90;
    private static final double JOULES_PER_KCAL = 4.184;

    @Override
    public boolean supports(EstimationInput input) {
        UserProfile profile = input.profile();
        return input.averageHeartRate() != null
                && input.averageHeartRate() >= MIN_EXERCISE_HEART_RATE
                && profile.weightKg() != null && profile.weightKg() > 0
                && profile.age() != null && profile.age() > 0
                && ("MALE".equals(profile.gender()) || "FEMALE".equals(profile.gender()));
    }

    @Override
    public CalorieEstimate estimate(EstimationInput input) {
        double hr = input.averageHeartRate();
        double kg = input.profile().weightKg();
        double age = input.profile().age();

        double kjPerMinute = "MALE".equals(input.profile().gender())
                ? -55.0969 + 0.6309 * hr + 0.1988 * kg + 0.2017 * age
                : -20.4022 + 0.4472 * hr - 0.1263 * kg + 0.074 * age;

        long kcal = Math.round(Math.max(0, kjPerMinute / JOULES_PER_KCAL) * input.durationMinutes());
        return new CalorieEstimate((int) kcal, CalorieMethod.HEART_RATE);
    }
}
