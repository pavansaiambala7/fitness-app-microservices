package com.fitness.activityservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Producer-side topology.
 *
 * <p>Every property carries a default. Without one, a service that started before
 * its configuration was available failed with an unresolvable-placeholder error
 * that pointed at a bean rather than at the real cause.
 *
 * <p>The queue is declared with the same dead-letter arguments the consumer uses.
 * RabbitMQ rejects a redeclaration whose arguments differ from the existing
 * queue, so producer and consumer must agree exactly.
 */
@Configuration
public class RabbitMqConfig {

    @Value("${rabbitmq.queue.name:activity.queue}")
    private String queue;

    @Value("${rabbitmq.exchange.name:fitness.exchange}")
    private String exchange;

    @Value("${rabbitmq.routing.key:activity.tracking}")
    private String routingKey;

    @Value("${rabbitmq.dlx.name:fitness.exchange.dlx}")
    private String dlxName;

    @Value("${rabbitmq.dlq.name:activity.queue.dlq}")
    private String dlqName;

    @Bean
    public DirectExchange activityExchange() {
        return new DirectExchange(exchange, true, false);
    }

    @Bean
    public Queue activityQueue() {
        return QueueBuilder.durable(queue)
                .deadLetterExchange(dlxName)
                .deadLetterRoutingKey(dlqName)
                .build();
    }

    @Bean
    public Binding activityBinding(Queue activityQueue, DirectExchange activityExchange) {
        return BindingBuilder.bind(activityQueue).to(activityExchange).with(routingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
