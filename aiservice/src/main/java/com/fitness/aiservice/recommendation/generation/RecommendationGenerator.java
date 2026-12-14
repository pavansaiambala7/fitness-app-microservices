package com.fitness.aiservice.recommendation.generation;

/**
 * One way to produce coaching advice - the strategy pattern again.
 *
 * <p>Spring injects every implementation, ordered by {@code @Order}; the service asks each in
 * turn and uses the first that is available and succeeds. The Gemini generator comes first;
 * the retrieval fallback, which needs no network and cannot fail, comes last - so a
 * recommendation is always produced, and its {@code generatedBy} says honestly which way.
 */
public sealed interface RecommendationGenerator permits GeminiRecommendationGenerator, RetrievalFallbackGenerator {

    /** Cheap check made before {@link #generate}; e.g. "is an API key configured at all?". */
    boolean isAvailable();

    RecommendationDraft generate(CoachingContext context) throws GenerationException;

    /** Checked: the caller must decide what to do when a generator fails (try the next one). */
    final class GenerationException extends Exception {
        public GenerationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
