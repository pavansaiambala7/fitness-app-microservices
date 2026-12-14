package com.fitness.aiservice.recommendation.generation;

import com.fitness.aiservice.recommendation.model.GeneratedBy;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Advice built from the retrieved passages plus formulas - no model, no network, cannot fail.
 * Last in line ({@code LOWEST_PRECEDENCE}), so a recommendation always exists, and labelled
 * {@code RETRIEVAL_FALLBACK} so it is never passed off as AI output.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public final class RetrievalFallbackGenerator implements RecommendationGenerator {

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public RecommendationDraft generate(CoachingContext context) {
        String summary = """
                Session summary for %s: %d minutes, about %d kcal.

                This guidance was assembled from the indexed sports-science knowledge base because \
                the AI coach was unavailable.

                %s""".formatted(context.activityType(), context.durationMinutes(), context.caloriesBurned(),
                context.ragContext());

        return new RecommendationDraft(summary,
                CoachingFormulas.dietGuidance(context),
                CoachingFormulas.hydrationPlan(context),
                CoachingFormulas.IMPROVEMENTS,
                CoachingFormulas.SUGGESTIONS,
                CoachingFormulas.SAFETY,
                CoachingFormulas.NUTRITION_TIPS,
                GeneratedBy.RETRIEVAL_FALLBACK);
    }
}
