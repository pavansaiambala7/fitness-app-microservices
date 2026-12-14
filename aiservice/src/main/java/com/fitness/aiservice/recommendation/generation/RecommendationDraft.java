package com.fitness.aiservice.recommendation.generation;

import com.fitness.aiservice.recommendation.model.GeneratedBy;

import java.util.List;

/** What a generator produces, before it is persisted. Lists are copied: the draft is immutable. */
public record RecommendationDraft(String summary, String dietGuidance, String hydrationPlan,
                                  List<String> improvements, List<String> workoutSuggestions,
                                  List<String> safety, List<String> nutritionTips, GeneratedBy generatedBy) {

    public RecommendationDraft {
        improvements = List.copyOf(improvements);
        workoutSuggestions = List.copyOf(workoutSuggestions);
        safety = List.copyOf(safety);
        nutritionTips = List.copyOf(nutritionTips);
    }
}
