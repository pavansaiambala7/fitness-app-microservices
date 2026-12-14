package com.fitness.userservice.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

import java.time.Instant;

/** One row of the append-only audit trail: who did what, when, and whether it worked. */
@Entity
@Table(name = "audit_log")
public class AuditEntry {

    public enum Outcome { SUCCESS, FAILURE }

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "audit_log_ids")
    @SequenceGenerator(name = "audit_log_ids", sequenceName = "audit_log_seq", allocationSize = 50)
    private Long id;

    @Column(length = 64)
    private String userId;

    @Column(nullable = false, length = 64)
    private String action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Outcome outcome;

    @Column(length = 1000)
    private String detail;

    @Column(length = 64)
    private String requestId;

    @Column(nullable = false)
    private Instant occurredAt;

    protected AuditEntry() {
    }

    public AuditEntry(String userId, String action, Outcome outcome, String detail, String requestId,
                      Instant occurredAt) {
        this.userId = userId;
        this.action = action;
        this.outcome = outcome;
        this.detail = detail;
        this.requestId = requestId;
        this.occurredAt = occurredAt;
    }

    public Long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getAction() {
        return action;
    }

    public Outcome getOutcome() {
        return outcome;
    }

    public String getDetail() {
        return detail;
    }

    public String getRequestId() {
        return requestId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
