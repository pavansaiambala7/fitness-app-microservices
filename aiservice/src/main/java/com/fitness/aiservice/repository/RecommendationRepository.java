package com.fitness.aiservice.repository;

import com.fitness.aiservice.model.Recommendation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RecommendationRepository extends MongoRepository<Recommendation, String> {

    Page<Recommendation> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);

    Optional<Recommendation> findByActivityIdAndUserId(String activityId, String userId);

    boolean existsByActivityId(String activityId);
}
