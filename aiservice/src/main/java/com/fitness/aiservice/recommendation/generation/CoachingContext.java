package com.fitness.aiservice.recommendation.generation;

import com.fitness.aiservice.client.UserProfile;
import com.fitness.common.messaging.ActivityLoggedMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Everything a generator needs, gathered once before any generator runs.
 *
 * @param ragContext retrieved passages, formatted for the prompt
 * @param grounded   false when no passage cleared the relevance threshold
 */
public record CoachingContext(ActivityLoggedMessage activity, Optional<UserProfile> profile, String ragContext,
                              boolean grounded) {

    private static final double REFERENCE_WEIGHT_KG = 70.0;

    public CoachingContext {
        Objects.requireNonNull(activity, "activity");
        profile = profile != null ? profile : Optional.empty();
    }

    public String activityType() {
        return activity.type() != null && !activity.type().isBlank() ? activity.type() : "GENERAL_WORKOUT";
    }

    public int durationMinutes() {
        return activity.durationMinutes() > 0 ? activity.durationMinutes() : 30;
    }

    public int caloriesBurned() {
        return activity.caloriesBurned() > 0 ? activity.caloriesBurned() : 300;
    }

    /** Bodyweight from the profile, else a stated reference weight. */
    public double weightKg() {
        return profile.map(UserProfile::weightKg).filter(kg -> kg > 0).orElse(REFERENCE_WEIGHT_KG);
    }

    public boolean hasPersonalWeight() {
        return profile.map(UserProfile::weightKg).filter(kg -> kg > 0).isPresent();
    }

    public String describeTelemetry() {
        List<String> parts = new ArrayList<>();
        if (activity.averageHeartRate() != null) parts.add("average heart rate " + activity.averageHeartRate() + " bpm");
        if (activity.distanceKm() != null) parts.add("distance " + activity.distanceKm() + " km");
        if (activity.stepsCount() != null) parts.add("steps " + activity.stepsCount());
        if (activity.volumeLoadKg() != null) parts.add("volume load " + activity.volumeLoadKg() + " kg");
        if (!activity.additionalMetrics().isEmpty()) parts.add(activity.additionalMetrics().toString());
        return parts.isEmpty() ? "none recorded" : String.join(", ", parts);
    }
}
