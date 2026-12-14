package com.fitness.activityservice.calories;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.Intensity;

import java.util.Objects;

/** Everything an estimator may use. The profile is {@link UserProfile#UNKNOWN} when unavailable, never null. */
public record EstimationInput(ActivityType type, int durationMinutes, Intensity intensity,
                              Integer averageHeartRate, UserProfile profile) {

    public EstimationInput {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(intensity, "intensity");
        profile = profile != null ? profile : UserProfile.UNKNOWN;
    }
}
