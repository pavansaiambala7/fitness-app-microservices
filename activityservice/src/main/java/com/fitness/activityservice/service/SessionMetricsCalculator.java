package com.fitness.activityservice.service;

import com.fitness.activityservice.calories.CalorieEstimate;
import com.fitness.activityservice.calories.CalorieEstimationService;
import com.fitness.activityservice.calories.EstimationInput;
import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.model.Activity;
import com.fitness.activityservice.model.CalorieMethod;
import org.springframework.stereotype.Component;

/**
 * Derives intensity and calories for a session. Shared by the API and the CSV import so a
 * session gets the same numbers whichever way it arrived.
 */
@Component
public class SessionMetricsCalculator {

    private final CalorieEstimationService estimation;

    public SessionMetricsCalculator(CalorieEstimationService estimation) {
        this.estimation = estimation;
    }

    /** A positive reported figure is kept as-is; otherwise calories are estimated. */
    public void apply(Activity activity, Integer reportedCalories, UserProfile profile) {
        activity.setIntensity(estimation.classifyIntensity(activity.getType(), activity.getDurationMinutes(),
                activity.getAverageHeartRate(), profile));
        if (reportedCalories != null && reportedCalories > 0) {
            activity.recordCalories(reportedCalories, CalorieMethod.REPORTED);
            return;
        }
        CalorieEstimate estimate = estimation.estimate(new EstimationInput(activity.getType(),
                activity.getDurationMinutes(), activity.getIntensity(), activity.getAverageHeartRate(), profile));
        activity.recordCalories(estimate.kcal(), estimate.method());
    }
}
