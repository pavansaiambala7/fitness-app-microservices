package com.fitness.activityservice.calories;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.Intensity;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Picks an estimator and classifies intensity.
 *
 * <p>Spring injects {@code List<CalorieEstimator>} with every bean of that type, already
 * sorted by {@code @Order}. The heart-rate estimator is first; the MET estimator, which
 * supports everything, is last - so a choice always exists.
 */
@Service
public class CalorieEstimationService {

    private static final int DEFAULT_AGE_FOR_HR_ZONES = 30;

    private final List<CalorieEstimator> estimators;

    public CalorieEstimationService(List<CalorieEstimator> estimators) {
        if (estimators.isEmpty()) {
            throw new IllegalStateException("At least one CalorieEstimator bean is required");
        }
        this.estimators = List.copyOf(estimators);
    }

    public CalorieEstimate estimate(EstimationInput input) {
        return estimators.stream()
                .filter(estimator -> estimator.supports(input))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No estimator supports " + input))
                .estimate(input);
    }

    /**
     * Heart rate, as a fraction of age-predicted maximum (220 - age), is the better signal
     * of effort, so it wins when present. Duration is only a proxy, weighted by how demanding
     * the activity is to begin with.
     */
    public Intensity classifyIntensity(ActivityType type, int durationMinutes, Integer averageHeartRate,
                                       UserProfile profile) {
        if (averageHeartRate != null && averageHeartRate > 0) {
            int age = profile.age() != null && profile.age() > 0 ? profile.age() : DEFAULT_AGE_FOR_HR_ZONES;
            double fractionOfMax = (double) averageHeartRate / (220 - age);
            if (fractionOfMax >= 0.80) return Intensity.HIGH;
            if (fractionOfMax >= 0.64) return Intensity.MODERATE;
            return Intensity.LOW;
        }
        double met = type.baseMet();
        if (met >= 8.0) return durationMinutes >= 20 ? Intensity.HIGH : Intensity.MODERATE;
        if (met >= 5.0) return durationMinutes >= 45 ? Intensity.HIGH : Intensity.MODERATE;
        if (met >= 3.0) return durationMinutes >= 60 ? Intensity.MODERATE : Intensity.LOW;
        return Intensity.LOW;
    }
}
