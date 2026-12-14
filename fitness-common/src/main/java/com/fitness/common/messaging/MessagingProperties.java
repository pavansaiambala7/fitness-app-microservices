package com.fitness.common.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * RabbitMQ topology names, bound from {@code fitness.messaging.*}.
 *
 * <p>A record bound by constructor: the values are immutable after startup, and every
 * component has a default so a service still starts if the config server has not delivered
 * the block. Replaces a dozen scattered {@code @Value("${rabbitmq...}")} fields.
 */
@ConfigurationProperties("fitness.messaging")
public record MessagingProperties(
        @DefaultValue("fitness.exchange") String exchange,
        @DefaultValue("activity.queue") String queue,
        @DefaultValue("activity.tracking") String routingKey,
        @DefaultValue("fitness.exchange.dlx") String deadLetterExchange,
        @DefaultValue("activity.queue.dlq") String deadLetterQueue) {
}
