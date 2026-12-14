package com.fitness.activityservice.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** One message waiting to be published, or already published. */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    public enum Status { PENDING, SENT, FAILED }

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 36)
    private String aggregateId;

    @Column(nullable = false, length = 64)
    private String eventType;

    @Column(nullable = false, length = 8000)
    private String payload;

    @Column(length = 64)
    private String requestId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private Instant nextAttemptAt;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant sentAt;

    @Column(length = 500)
    private String lastError;

    protected OutboxEvent() {
    }

    private OutboxEvent(String aggregateId, String eventType, String payload, String requestId, Instant now) {
        this.id = UUID.randomUUID().toString();
        this.aggregateId = Objects.requireNonNull(aggregateId);
        this.eventType = Objects.requireNonNull(eventType);
        this.payload = Objects.requireNonNull(payload);
        this.requestId = requestId;
        this.status = Status.PENDING;
        this.nextAttemptAt = now;
        this.createdAt = now;
    }

    public static OutboxEvent pending(String aggregateId, String eventType, String payload, String requestId,
                                      Instant now) {
        return new OutboxEvent(aggregateId, eventType, payload, requestId, now);
    }

    public void markSent(Instant now) {
        status = Status.SENT;
        sentAt = now;
        lastError = null;
    }

    /**
     * Schedules a retry with exponential backoff - 2 s, 4 s, 8 s ... capped at five minutes -
     * and gives up after {@code maxAttempts}, leaving the row FAILED for an operator to inspect.
     */
    public void markFailed(String error, Instant now, int maxAttempts) {
        attempts++;
        lastError = error == null ? null : error.substring(0, Math.min(error.length(), 500));
        if (attempts >= maxAttempts) {
            status = Status.FAILED;
            return;
        }
        long seconds = Math.min(300, 1L << Math.min(attempts, 20));
        nextAttemptAt = now.plus(Duration.ofSeconds(seconds));
    }

    public String getId() {
        return id;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayload() {
        return payload;
    }

    public String getRequestId() {
        return requestId;
    }

    public Status getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof OutboxEvent that && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode(); // assigned in the constructor, never changes
    }
}
