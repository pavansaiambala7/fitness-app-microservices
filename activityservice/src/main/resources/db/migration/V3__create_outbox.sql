-- Transactional outbox. An event is written to this table in the same transaction as the
-- activity it describes, so either both are stored or neither is. A relay then publishes
-- pending rows to RabbitMQ and marks them sent - see OutboxRelay.

CREATE TABLE outbox_events (
    id              VARCHAR(36)   NOT NULL,
    aggregate_id    VARCHAR(36)   NOT NULL,
    event_type      VARCHAR(64)   NOT NULL,
    payload         VARCHAR(8000) NOT NULL,
    request_id      VARCHAR(64)   NULL,
    status          VARCHAR(16)   NOT NULL,
    attempts        INT           NOT NULL,
    next_attempt_at DATETIME(6)   NOT NULL,
    created_at      DATETIME(6)   NOT NULL,
    sent_at         DATETIME(6)   NULL,
    last_error      VARCHAR(500)  NULL,
    PRIMARY KEY (id),
    -- The relay's query: pending rows that are due, oldest first.
    INDEX idx_outbox_due (status, next_attempt_at, created_at)
) ENGINE = InnoDB;
