package com.fitness.aiservice.service;

import com.fitness.aiservice.exception.RecommendationPendingException;
import com.fitness.aiservice.model.Recommendation;
import com.fitness.aiservice.repository.RecommendationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Read path for stored recommendations.
 *
 * <p>This service deliberately does not generate anything on read. The previous
 * version fabricated a plausible-looking activity ("CARDIO, 45 minutes, 450
 * kcal") for any unknown id and ran it through the model, so a user was shown
 * confident advice about a session they never did - and, since the dashboard
 * polled every five seconds, each poll spent another model call to do it.
 * Generation belongs in the message listener; a read either finds a
 * recommendation or reports that one is still pending.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RecommendationService {

    private static final int MAX_PAGE_SIZE = 50;

    private final RecommendationRepository recommendationRepository;

    public List<Recommendation> getUserRecommendations(String userId, int page, int size) {
        int capped = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Recommendation> results = recommendationRepository
                .findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(Math.max(page, 0), capped));
        return results.getContent();
    }

    public Recommendation getActivityRecommendation(String userId, String activityId) {
        return recommendationRepository.findByActivityIdAndUserId(activityId, userId)
                .orElseThrow(() -> new RecommendationPendingException(
                        "No recommendation yet for activity " + activityId
                                + ". It is generated asynchronously shortly after the activity is logged."));
    }
}
