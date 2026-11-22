package com.fitness.aiservice.exception;

/**
 * The activity is known but its recommendation has not been generated yet. This
 * is a normal race - the activity service returns before the async AI pipeline
 * finishes - so it maps to 202 rather than an error.
 */
public class RecommendationPendingException extends RuntimeException {
    public RecommendationPendingException(String message) {
        super(message);
    }
}
