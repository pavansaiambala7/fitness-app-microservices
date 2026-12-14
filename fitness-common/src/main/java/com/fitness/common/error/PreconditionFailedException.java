package com.fitness.common.error;

import java.util.Map;

/**
 * An {@code If-Match} precondition did not hold: the client edited a version of the
 * resource that someone else has since changed (HTTP 412).
 *
 * <p>This is the HTTP half of optimistic locking. JPA's {@code @Version} only protects two
 * transactions that overlap in time; it cannot see that a user loaded a form ten minutes
 * ago and is now submitting stale data. Comparing the client's ETag with the current
 * version catches that "lost update".
 */
public final class PreconditionFailedException extends FitnessException {

    private final long currentVersion;

    public PreconditionFailedException(String resource, long currentVersion) {
        super(ErrorCode.PRECONDITION_FAILED,
                resource + " was modified by another request. Reload it and apply your change again.");
        this.currentVersion = currentVersion;
    }

    @Override
    public Map<String, Object> properties() {
        return Map.of("currentVersion", currentVersion);
    }
}
