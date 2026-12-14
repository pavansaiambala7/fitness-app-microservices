package com.fitness.common.error;

import java.util.Map;

/**
 * Root of every exception this platform throws on purpose.
 *
 * <p>The class is {@code sealed}: the compiler knows the complete list of subtypes, so
 * nobody can add a new failure mode without it appearing here, and it is always clear
 * which {@link ErrorCode} a given exception produces. It is unchecked because callers
 * almost never recover from these locally - they propagate to the web layer, which
 * turns them into a problem response.
 */
public abstract sealed class FitnessException extends RuntimeException
        permits ResourceNotFoundException,
                DuplicateResourceException,
                BusinessRuleException,
                PreconditionFailedException,
                UpstreamServiceException {

    private final ErrorCode errorCode;

    protected FitnessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    protected FitnessException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** Extra, client-safe properties to add to the problem body. Empty by default. */
    public Map<String, Object> properties() {
        return Map.of();
    }
}
