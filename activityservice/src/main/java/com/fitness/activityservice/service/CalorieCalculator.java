package com.fitness.activityservice.service;

import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.Intensity;
import org.springframework.stereotype.Component;

/**
 * Estimates energy expenditure when the client does not supply a calorie figure.
 *
 * <p>Uses the standard MET equation:
 * <pre>
 *   kcal = MET x 3.5 x bodyweight_kg / 200 x minutes
 * </pre>
 * where 3.5 ml O2/kg/min is one MET and 200 converts millilitres of oxygen to
 * kilocalories (1 L O2 ~ 5 kcal).
 *
 * <p>Intensity scales the base MET. It is inferred from heart rate when available
 * — heart rate reflects actual exertion, whereas duration only correlates with it.
 */
@Component
public class CalorieCalculator {

    private static final double DEFAULT_WEIGHT_KG = 70.0;
    private static final double MET_OXYGEN_ML_PER_KG_MIN = 3.5;
    private static final double ML_O2_TO_KCAL_DIVISOR = 200.0;

    /** Age-predicted maximum heart rate (Fox formula) for the intensity bands. */
    private static final int ASSUMED_AGE_FOR_HR_ZONES = 30;

    public int estimateCalories(ActivityType type, int durationMinutes, Double weightKg, Intensity intensity) {
        double weight = weightKg != null && weightKg > 0 ? weightKg : DEFAULT_WEIGHT_KG;
        double met = type.getBaseMet() * (intensity != null ? intensity.getMetMultiplier() : 1.0);

        double kcalPerMinute = met * MET_OXYGEN_ML_PER_KG_MIN * weight / ML_O2_TO_KCAL_DIVISOR;
        return (int) Math.round(kcalPerMinute * durationMinutes);
    }

    /**
     * Heart rate is the better signal, so it wins when present. Duration is only
     * a proxy: a long easy walk is not high intensity, which the previous
     * duration-only rule got backwards.
     */
    public Intensity determineIntensity(Integer averageHeartRate, int durationMinutes, ActivityType type) {
        if (averageHeartRate != null && averageHeartRate > 0) {
            int hrMax = 220 - ASSUMED_AGE_FOR_HR_ZONES;
            double pctMax = (double) averageHeartRate / hrMax;
            if (pctMax >= 0.80) return Intensity.HIGH;
            if (pctMax >= 0.64) return Intensity.MODERATE;
            return Intensity.LOW;
        }

        // Without heart rate, fall back to the activity's own demand profile,
        // nudged by how long the session ran.
        double met = type.getBaseMet();
        if (met >= 8.0) return durationMinutes >= 20 ? Intensity.HIGH : Intensity.MODERATE;
        if (met >= 5.0) return durationMinutes >= 45 ? Intensity.HIGH : Intensity.MODERATE;
        if (met >= 3.0) return durationMinutes >= 60 ? Intensity.MODERATE : Intensity.LOW;
        return Intensity.LOW;
    }
}
