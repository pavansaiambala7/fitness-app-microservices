package com.fitness.aiservice.messaging;

import com.fitness.aiservice.recommendation.RecommendationService;
import com.fitness.common.messaging.ActivityLoggedMessage;
import com.fitness.common.web.RequestContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * Consumes committed activities from RabbitMQ and stores a recommendation for each.
 *
 * <ul>
 *   <li><b>Topology</b> - {@code #{@activityQueue.name}} reads the queue name from the queue bean
 *       declared once in fitness-common, with the dead-letter arguments the producer uses. The
 *       old consumer declared the queue without them, so whichever service started second got
 *       {@code PRECONDITION_FAILED} from the broker.</li>
 *   <li><b>Correlation</b> - the producer copies its request id into a message header; it goes
 *       into the MDC here, so the log lines of both services share one id.</li>
 *   <li><b>Failure handling</b> - a malformed message can never succeed, so it is rejected
 *       without requeue and lands on the dead-letter queue at once. Anything else (a database
 *       blip) propagates and is retried by the container's bounded retry policy, then
 *       dead-lettered. Model failures never get here: generation falls back instead.</li>
 *   <li><b>Idempotency</b> - delivery is at least once. A redelivery finds the existing row and
 *       does nothing; two consumers racing on one activity are separated by the unique key.</li>
 * </ul>
 */
@Component
public class ActivityMessageListener {

    private static final Logger log = LoggerFactory.getLogger(ActivityMessageListener.class);

    private final RecommendationService recommendations;

    public ActivityMessageListener(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    @RabbitListener(queues = "#{@activityQueue.name}")
    public void onActivityLogged(ActivityLoggedMessage message,
                                 @Header(name = RequestContext.REQUEST_ID_HEADER, required = false) String requestId) {
        if (requestId != null) {
            MDC.put(RequestContext.MDC_REQUEST_ID, requestId);
        }
        try {
            if (message == null || message.activityId() == null || message.userId() == null) {
                throw new AmqpRejectAndDontRequeueException("Activity message without activityId/userId");
            }
            recommendations.createFor(message).ifPresentOrElse(
                    created -> log.info("Stored {} recommendation for activity {}",
                            created.generatedBy(), created.activityId()),
                    () -> log.debug("Recommendation for activity {} already exists", message.activityId()));
        } catch (DataIntegrityViolationException e) {
            // Only a lost race on the unique activity key is harmless. Any other constraint
            // failure (a value too long, a NOT NULL) is a real error: swallowing it would drop
            // the recommendation without a trace, so it is rethrown for retry and the DLQ.
            if (!recommendations.existsFor(message.activityId())) {
                throw e;
            }
            log.debug("Concurrent recommendation for activity {}; keeping the existing one", message.activityId());
        } finally {
            MDC.remove(RequestContext.MDC_REQUEST_ID); // listener threads are pooled too
        }
    }
}
