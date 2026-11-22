package com.fitness.aiservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.List;

@Document(collection = "recommendations")
@CompoundIndex(name = "idx_user_created", def = "{'userId': 1, 'createdAt': -1}")
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Recommendation {
    @Id
    private String id;

    /** Unique so a redelivered message cannot create a second recommendation. */
    @Indexed(unique = true, sparse = true)
    private String activityId;

    private String userId;
    private String activityType;
    private int duration;
    private int caloriesBurned;

    private String recommendation;
    private String dietGuidance;
    private String hydrationPlan;
    private List<String> improvements;
    private List<String> suggestions;
    private List<String> safety;
    private List<String> nutritionTips;

    /** GEMINI_RAG or RETRIEVAL_FALLBACK - the client shows this so formula output is never passed off as AI. */
    private String generatedBy;

    /** False when no indexed passage cleared the relevance threshold for this activity. */
    private boolean ragGrounded;

    @CreatedDate
    private LocalDateTime createdAt;
}
