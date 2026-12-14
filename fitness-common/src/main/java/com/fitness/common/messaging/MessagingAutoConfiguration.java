package com.fitness.common.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.web.RequestContext;
import org.slf4j.MDC;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitTemplateCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * RabbitMQ topology and conversion shared by the producer (activity service) and the
 * consumer (AI service).
 *
 * <p>Both sides must declare the queue with <em>identical</em> arguments: RabbitMQ refuses to
 * redeclare an existing queue with different ones ({@code PRECONDITION_FAILED}). The two
 * services used to declare it differently - one with dead-letter arguments, one without - so
 * whichever started second failed. Declaring it in one place makes that impossible.
 *
 * <pre>
 *   fitness.exchange --activity.tracking--> activity.queue --(rejected)--> fitness.exchange.dlx --> activity.queue.dlq
 * </pre>
 *
 * <p>{@link ConditionalOnClass} keeps this inert in services without Spring AMQP on the
 * classpath: the condition is evaluated from bytecode before the class is loaded, so the
 * missing types never cause a {@code NoClassDefFoundError}.
 */
@AutoConfiguration
@ConditionalOnClass(RabbitTemplate.class)
@EnableConfigurationProperties(MessagingProperties.class)
public class MessagingAutoConfiguration {

    @Bean
    public DirectExchange activityExchange(MessagingProperties properties) {
        return new DirectExchange(properties.exchange(), true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange(MessagingProperties properties) {
        return new DirectExchange(properties.deadLetterExchange(), true, false);
    }

    @Bean
    public Queue activityQueue(MessagingProperties properties) {
        return QueueBuilder.durable(properties.queue())
                .deadLetterExchange(properties.deadLetterExchange())
                .deadLetterRoutingKey(properties.deadLetterQueue())
                .build();
    }

    @Bean
    public Queue deadLetterQueue(MessagingProperties properties) {
        return QueueBuilder.durable(properties.deadLetterQueue()).build();
    }

    @Bean
    public Binding activityBinding(Queue activityQueue, DirectExchange activityExchange,
                                   MessagingProperties properties) {
        return BindingBuilder.bind(activityQueue).to(activityExchange).with(properties.routingKey());
    }

    @Bean
    public Binding deadLetterBinding(Queue deadLetterQueue, DirectExchange deadLetterExchange,
                                     MessagingProperties properties) {
        return BindingBuilder.bind(deadLetterQueue).to(deadLetterExchange).with(properties.deadLetterQueue());
    }

    /** Uses Boot's ObjectMapper so dates serialise the same way on the wire as over HTTP. */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    /**
     * Copies the correlation id from the MDC onto every outgoing message, so the consumer
     * can log under the same id as the HTTP request that caused the message.
     */
    @Bean
    public RabbitTemplateCustomizer correlationIdPropagation() {
        return template -> template.addBeforePublishPostProcessors(message -> {
            String requestId = MDC.get(RequestContext.MDC_REQUEST_ID);
            if (requestId != null) {
                message.getMessageProperties().setHeader(RequestContext.REQUEST_ID_HEADER, requestId);
            }
            return message;
        });
    }
}
