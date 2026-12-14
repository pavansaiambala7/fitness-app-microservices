package com.fitness.userservice.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Writes audit rows in a transaction of their own.
 *
 * <h2>{@code REQUIRES_NEW}</h2>
 * The default propagation, {@code REQUIRED}, joins whatever transaction is already active.
 * If the audited operation fails, that transaction rolls back - and an audit row written
 * inside it would roll back too, erasing the record of the failure. {@code REQUIRES_NEW}
 * suspends the caller's transaction, opens a separate one, commits it, and then resumes
 * the caller's: the audit row survives whatever happens to the business change.
 *
 * <p>It has to be a separate bean. Calling a {@code @Transactional} method from another
 * method of the same class bypasses the proxy, and the propagation setting would silently
 * not apply.
 */
@Component
public class AuditRecorder {

    private static final Logger log = LoggerFactory.getLogger(AuditRecorder.class);
    private static final int MAX_DETAIL = 1000;

    private final AuditEntryRepository repository;
    private final Clock clock;

    public AuditRecorder(AuditEntryRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String userId, String action, AuditEntry.Outcome outcome, String detail, String requestId) {
        String trimmed = detail != null && detail.length() > MAX_DETAIL ? detail.substring(0, MAX_DETAIL) : detail;
        repository.save(new AuditEntry(userId, action, outcome, trimmed, requestId, Instant.now(clock)));
        log.debug("Audit {} {} for {}", action, outcome, userId);
    }
}
