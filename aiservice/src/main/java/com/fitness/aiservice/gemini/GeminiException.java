package com.fitness.aiservice.gemini;

import java.time.Duration;
import java.util.Optional;

/**
 * The model could not produce a usable answer. Checked, deliberately: every caller must decide
 * what happens next (here: fall back to retrieval-only advice), and the compiler enforces that.
 */
public class GeminiException extends Exception {

    private final int status;
    private final boolean retryable;
    private final Duration retryAfter;

    public GeminiException(String message, int status, boolean retryable, Throwable cause) {
        this(message, status, retryable, null, cause);
    }

    public GeminiException(String message, int status, boolean retryable, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.retryable = retryable;
        this.retryAfter = retryAfter;
    }

    public int status() {
        return status;
    }

    public boolean retryable() {
        return retryable;
    }

    /** The server's {@code Retry-After}, when it sent one. */
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
