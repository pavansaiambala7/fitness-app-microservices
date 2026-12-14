package com.fitness.activityservice.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.messaging.ActivityLoggedMessage;
import com.fitness.common.messaging.MessagingProperties;
import com.fitness.common.web.RequestContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * Publishes outbox events to RabbitMQ: the second half of the transactional outbox.
 *
 * <h2>Why an outbox</h2>
 * Writing the activity and publishing the message are two systems; no transaction spans both.
 * Publishing after the commit (the previous approach) loses the message if the process dies in
 * between. Here the message is a row written in the <em>same</em> transaction as the activity,
 * so it cannot be lost; this relay delivers it afterwards, retrying until RabbitMQ confirms.
 *
 * <h2>Delivery guarantee: at least once</h2>
 * An event is marked SENT only after the broker confirms it (publisher confirms). If the
 * process dies after the confirm but before the commit, the event is sent again on the next
 * run - so the consumer must be idempotent, which the AI service is (unique activity id).
 *
 * <h2>Scheduling</h2>
 * {@code @Scheduled(fixedDelay)} waits for one run to finish before starting the next, so runs
 * on one instance never overlap; across instances, {@code SKIP LOCKED} keeps them apart.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    static final String ACTIVITY_LOGGED = "ACTIVITY_LOGGED";

    private final OutboxRepository outbox;
    private final RabbitTemplate rabbitTemplate;
    private final MessagingProperties messaging;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;
    private final Properties properties;
    private final Clock clock;

    public OutboxRelay(OutboxRepository outbox, RabbitTemplate rabbitTemplate, MessagingProperties messaging,
                       ObjectMapper objectMapper, TransactionTemplate transaction, Properties properties, Clock clock) {
        this.outbox = outbox;
        this.rabbitTemplate = rabbitTemplate;
        this.messaging = messaging;
        this.objectMapper = objectMapper;
        this.transaction = transaction;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${fitness.outbox.poll-interval:PT2S}", initialDelayString = "PT10S")
    public void scheduledRelay() {
        if (properties.enabled()) {
            relayPending();
        }
    }

    /** Drains due events in batches; returns how many were sent. */
    public int relayPending() {
        int total = 0;
        int sent;
        do {
            Integer batch = transaction.execute(status -> relayOneBatch());
            sent = batch == null ? 0 : batch;
            total += sent;
        } while (sent == properties.batchSize());
        return total;
    }

    /** One transaction: claim a batch (row locks held until commit), publish, record outcomes. */
    private int relayOneBatch() {
        List<OutboxEvent> batch = outbox.claimDueBatch(clock.instant(), properties.batchSize());
        int sent = 0;
        for (OutboxEvent event : batch) {
            try {
                publish(event);
                event.markSent(clock.instant());
                sent++;
            } catch (RuntimeException | JsonProcessingException e) {
                // Per event, not per batch: one poison event must not roll back (and so
                // re-send) the others, nor be retried forever without being counted.
                event.markFailed(e.getMessage(), clock.instant(), properties.maxAttempts());
                log.warn("Outbox event {} not published (attempt {}): {}", event.getId(), event.getAttempts(),
                        e.getMessage());
            }
        }
        return sent; // the dirty-checked status changes are flushed on commit
    }

    private void publish(OutboxEvent event) throws JsonProcessingException {
        ActivityLoggedMessage message = objectMapper.readValue(event.getPayload(), ActivityLoggedMessage.class);
        // invoke(...) runs both calls on one channel, which waitForConfirmsOrDie needs.
        rabbitTemplate.invoke(operations -> {
            operations.convertAndSend(messaging.exchange(), messaging.routingKey(), message, amqpMessage -> {
                amqpMessage.getMessageProperties().setMessageId(event.getId()); // lets consumers deduplicate
                if (event.getRequestId() != null) {
                    amqpMessage.getMessageProperties().setHeader(RequestContext.REQUEST_ID_HEADER, event.getRequestId());
                }
                return amqpMessage;
            });
            operations.waitForConfirmsOrDie(properties.confirmTimeout().toMillis());
            return null;
        });
    }

    /** {@code fitness.outbox.*} */
    @ConfigurationProperties("fitness.outbox")
    public record Properties(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("50") int batchSize,
            @DefaultValue("10") int maxAttempts,
            @DefaultValue("5s") Duration confirmTimeout) {
    }
}
