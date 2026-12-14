package com.fitness.aiservice.recommendation;

import com.fitness.aiservice.recommendation.model.AdviceCategory;
import com.fitness.aiservice.recommendation.model.AdviceItem;
import com.fitness.aiservice.recommendation.model.GeneratedBy;
import com.fitness.aiservice.recommendation.model.Recommendation;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** API shape of a recommendation. Field names are the ones the dashboard already reads. */
public record RecommendationResponse(
        String id,
        String activityId,
        String userId,
        String activityType,
        int duration,
        int caloriesBurned,
        String recommendation,
        String dietGuidance,
        String hydrationPlan,
        List<String> improvements,
        List<String> suggestions,
        List<String> safety,
        List<String> nutritionTips,
        GeneratedBy generatedBy,
        boolean ragGrounded,
        Instant createdAt) {

    /**
     * Splits the single ordered item list back into the four lists. {@code groupingBy} into
     * an {@link EnumMap} - a map backed by an array indexed by the enum's ordinal, the most
     * compact and fastest map there is for enum keys - with {@code mapping} keeping only the text.
     */
    public static RecommendationResponse from(Recommendation entity) {
        Map<AdviceCategory, List<String>> byCategory = entity.getItems().stream()
                .collect(Collectors.groupingBy(AdviceItem::category,
                        () -> new EnumMap<>(AdviceCategory.class),
                        Collectors.mapping(AdviceItem::text, Collectors.toList())));

        return new RecommendationResponse(
                entity.getId(),
                entity.getActivityId(),
                entity.getUserId(),
                entity.getActivityType(),
                entity.getDurationMinutes(),
                entity.getCaloriesBurned(),
                entity.getSummary(),
                entity.getDietGuidance(),
                entity.getHydrationPlan(),
                byCategory.getOrDefault(AdviceCategory.IMPROVEMENT, List.of()),
                byCategory.getOrDefault(AdviceCategory.WORKOUT_SUGGESTION, List.of()),
                byCategory.getOrDefault(AdviceCategory.SAFETY, List.of()),
                byCategory.getOrDefault(AdviceCategory.NUTRITION_TIP, List.of()),
                entity.getGeneratedBy(),
                entity.isRagGrounded(),
                entity.getCreatedAt());
    }
}
