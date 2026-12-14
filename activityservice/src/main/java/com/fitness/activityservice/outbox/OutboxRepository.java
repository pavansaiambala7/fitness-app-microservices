package com.fitness.activityservice.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface OutboxRepository extends JpaRepository<OutboxEvent, String> {

    /**
     * Claims the next batch of due events for this transaction.
     *
     * <p>{@code FOR UPDATE} row-locks what it reads until the transaction ends, so no other
     * relay can claim the same rows. {@code SKIP LOCKED} (MySQL 8+, PostgreSQL 9.5+) makes another
     * relay skip rows already locked instead of waiting for them. Two service instances relaying
     * at once therefore split the work between them: each event is published by exactly one.
     *
     * <p>A native query because JPQL has no SKIP LOCKED. Must run inside a transaction.
     */
    @Query(value = """
            SELECT * FROM outbox_events
            WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY created_at
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> claimDueBatch(@Param("now") Instant now, @Param("batchSize") int batchSize);

    long countByStatus(OutboxEvent.Status status);

    List<OutboxEvent> findByAggregateId(String aggregateId);
}
