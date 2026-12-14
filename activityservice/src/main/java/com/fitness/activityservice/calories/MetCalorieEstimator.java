package com.fitness.activityservice.calories;

import com.fitness.activityservice.model.CalorieMethod;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The fallback that always applies: the standard MET equation
 * <pre>
 *   kcal = MET x 3.5 x bodyweight_kg / 200 x minutes
 * </pre>
 * where 3.5 ml O2/kg/min is one MET and 200 converts millilitres of oxygen to kilocalories
 * (1 L O2 ~ 5 kcal). Intensity scales the base MET. Without a profile it assumes a 70 kg
 * reference adult.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public final class MetCalorieEstimator implements CalorieEstimator {

    static final double DEFAULT_WEIGHT_KG = 70.0;
    private static final double OXYGEN_ML_PER_KG_MIN = 3.5;
    private static final double ML_O2_TO_KCAL_DIVISOR = 200.0;

    @Override
    public boolean supports(EstimationInput input) {
        return true;
    }

    @Override
    public CalorieEstimate estimate(EstimationInput input) {
        Double profileWeight = input.profile().weightKg();
        double weight = profileWeight != null && profileWeight > 0 ? profileWeight : DEFAULT_WEIGHT_KG;
        double met = input.type().baseMet() * input.intensity().metMultiplier();
        double kcalPerMinute = met * OXYGEN_ML_PER_KG_MIN * weight / ML_O2_TO_KCAL_DIVISOR;
        return new CalorieEstimate((int) Math.round(kcalPerMinute * input.durationMinutes()), CalorieMethod.MET);
    }
}
