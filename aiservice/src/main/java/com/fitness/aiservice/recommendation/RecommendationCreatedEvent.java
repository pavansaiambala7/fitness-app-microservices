package com.fitness.aiservice.recommendation;

/** Published inside the transaction that stores a recommendation; delivered after it commits. */
public record RecommendationCreatedEvent(RecommendationResponse recommendation) {
}
