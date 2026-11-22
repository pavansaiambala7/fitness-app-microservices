package com.fitness.aiservice.service;

import com.fitness.aiservice.model.Activity;
import com.fitness.aiservice.model.Recommendation;
import com.fitness.aiservice.repository.RecommendationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class ActivityMessageListener {

    private final ActivityAIService aiService;
    private final RecommendationRepository recommendationRepository;

    /**
     * Consumes completed activities and stores a recommendation.
     *
     * <p>Anything unrecoverable is rejected without requeue so it lands on the DLQ.
     * Letting an exception propagate would have the broker redeliver the same
     * message indefinitely, which pins a consumer thread and never makes progress.
     */
    @RabbitListener(queues = "${rabbitmq.queue.name:activity.queue}")
    public void processActivity(Activity activity) {
        if (activity == null || activity.getId() == null) {
            throw new AmqpRejectAndDontRequeueException("Activity message has no id; routing to DLQ");
        }

        // Deliveries are at-least-once, so the same activity can arrive twice.
        if (recommendationRepository.existsByActivityId(activity.getId())) {
            log.debug("Recommendation already exists for activity {}, skipping", activity.getId());
            return;
        }

        try {
            Recommendation recommendation = aiService.generateRecommendation(activity);
            recommendationRepository.save(recommendation);
            log.info("Stored {} recommendation for activity {}",
                    recommendation.getGeneratedBy(), activity.getId());
        } catch (DuplicateKeyException e) {
            // Two consumers raced on the same activity; the other one won. Not an error.
            log.debug("Concurrent insert for activity {}, keeping the existing recommendation", activity.getId());
        } catch (Exception e) {
            log.error("Could not process activity {}; routing to DLQ", activity.getId(), e);
            throw new AmqpRejectAndDontRequeueException("Recommendation generation failed", e);
        }
    }
}
