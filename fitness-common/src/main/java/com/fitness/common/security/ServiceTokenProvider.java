package com.fitness.common.security;

/**
 * Supplies the bearer token a service presents when it calls another service on its own
 * behalf - for example the AI service fetching a profile while it processes a RabbitMQ
 * message, where there is no end-user request (and so no user token) at all.
 *
 * <p>A functional interface, so a test can pass {@code () -> "test-token"}.
 */
@FunctionalInterface
public interface ServiceTokenProvider {

    /** The token to send, or {@code null} to send the request without one. */
    String currentToken();
}
