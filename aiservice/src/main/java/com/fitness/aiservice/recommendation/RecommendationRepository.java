package com.fitness.aiservice.recommendation;

import com.fitness.aiservice.recommendation.model.Recommendation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Transactional(readOnly = true)
public interface RecommendationRepository extends JpaRepository<Recommendation, String> {

    Page<Recommendation> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);

    /** Scoped by owner: another user's activity id finds nothing. */
    Optional<Recommendation> findByActivityIdAndUserId(String activityId, String userId);

    boolean existsByActivityId(String activityId);
}
