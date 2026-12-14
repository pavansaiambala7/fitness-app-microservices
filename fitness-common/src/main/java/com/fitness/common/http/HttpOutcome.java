package com.fitness.common.http;

import java.util.Optional;

/**
 * The result of a call to another service.
 *
 * <p>A <em>sealed</em> interface with record implementations - Java's algebraic data type. A
 * caller handles every case with a {@code switch}, and because the hierarchy is sealed the
 * compiler checks the switch is exhaustive: add a fourth outcome and every caller that
 * forgot it stops compiling.
 *
 * <pre>{@code
 * return switch (client.get("/api/users/{id}", Profile.class, id)) {
 *     case HttpOutcome.Success<Profile>(Profile body) -> Optional.of(body);
 *     case HttpOutcome.NotFound<Profile> notFound     -> Optional.empty();
 *     case HttpOutcome.Failure<Profile> failure       -> { log.warn(...); yield Optional.empty(); }
 * };
 * }</pre>
 *
 * Exceptions would work too, but "not found" and "service is down" are expected outcomes of
 * a network call, not exceptional ones, and modelling them as values makes the caller decide.
 */
public sealed interface HttpOutcome<T> {

    record Success<T>(T body) implements HttpOutcome<T> {
    }

    record NotFound<T>() implements HttpOutcome<T> {
    }

    /**
     * @param status the HTTP status, or 0 when no response arrived (timeout, refused connection)
     * @param reason human-readable, safe to log
     * @param cause  the underlying exception, if any
     */
    record Failure<T>(int status, String reason, Throwable cause) implements HttpOutcome<T> {

        public boolean isTimeout() {
            return cause instanceof java.net.http.HttpTimeoutException;
        }
    }

    default Optional<T> toOptional() {
        return this instanceof Success<T>(T body) ? Optional.ofNullable(body) : Optional.empty();
    }
}
