package com.fitness.common.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * The event the activity service publishes after an activity has been committed, and the
 * AI service consumes to generate a recommendation.
 *
 * <p>This record is the <em>contract</em> between the two services, which is why it lives
 * in the shared module rather than being duplicated (and drifting) on each side. Unknown
 * properties are ignored on read so a producer can add a field before every consumer has
 * been redeployed.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ActivityLoggedMessage(
        String activityId,
        String userId,
        String type,
        int durationMinutes,
        int caloriesBurned,
        boolean caloriesEstimated,
        String calorieMethod,
        String intensity,
        Integer averageHeartRate,
        Double distanceKm,
        Integer stepsCount,
        Double volumeLoadKg,
        LocalDateTime startTime,
        Map<String, Object> additionalMetrics) {

    public ActivityLoggedMessage {
        additionalMetrics = additionalMetrics == null ? Map.of() : Map.copyOf(additionalMetrics);
    }
}
