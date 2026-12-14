package com.fitness.aiservice.recommendation.generation;

import java.util.List;

/**
 * Deterministic sports-science guidance, shared by both generators: the fallback uses it for
 * everything, the Gemini generator for any field the model left empty.
 */
final class CoachingFormulas {

    private CoachingFormulas() {
    }

    /**
     * Post-session nutrition dosed per kilogram, as the literature expresses it: 0.3 g/kg of
     * protein maximally stimulates muscle protein synthesis; carbohydrate scales with the
     * glycogen the session used.
     */
    static String dietGuidance(CoachingContext context) {
        double weight = context.weightKg();
        int protein = (int) Math.round(weight * 0.3);
        int carbs = (int) Math.round(Math.min(weight * 1.0, context.caloriesBurned() * 0.15));
        return """
                Post-session nutrition (%s %.0f kg):
                - Protein: %d g of a fast-digesting source within about 60 minutes.
                - Carbohydrate: %d g to replace the glycogen used in this session.
                - Across the day: 1.6-2.2 g of protein per kg spread over 3-5 meals."""
                .formatted(context.hasPersonalWeight() ? "for your" : "assuming a reference bodyweight of",
                        weight, protein, carbs);
    }

    /** ACSM: replace 125-150% of fluid lost; loss estimated from duration and intensity. */
    static String hydrationPlan(CoachingContext context) {
        boolean high = "HIGH".equalsIgnoreCase(context.activity().intensity());
        int sweatRateMlPerHour = high ? 1200 : 800;
        int lossMl = (int) Math.round(sweatRateMlPerHour * (context.durationMinutes() / 60.0));
        return """
                Rehydration:
                - Estimated sweat loss this session: about %d ml.
                - Drink roughly %d ml over the next 2-4 hours (replace ~135%% of losses).
                - Replace about %d mg of sodium alongside it, from food or an electrolyte drink.
                - Weigh yourself before and after training for a far more accurate figure."""
                .formatted(lossMl, Math.round(lossMl * 1.35), lossMl);
    }

    static final List<String> IMPROVEMENTS = List.of(
            "Keep the bulk of easy sessions genuinely easy - conversational pace, not moderate",
            "Control the lowering phase of compound lifts over roughly three seconds",
            "Leave at least 48 hours before repeating a maximal session for the same muscles");

    static final List<String> SUGGESTIONS = List.of(
            "Zone 2 recovery walk or easy swim, 25-30 minutes",
            "Hip and ankle mobility sequence, 15 minutes",
            "Anti-rotation core work: Pallof press and suitcase carries");

    static final List<String> SAFETY = List.of(
            "Warm up for 8-10 minutes before heavy lifting or sprint work",
            "Track morning resting heart rate; a sustained rise suggests under-recovery",
            "Keep long static stretches away from maximal strength or power sessions");

    static final List<String> NUTRITION_TIPS = List.of(
            "Spread protein across the day rather than loading it into one meal",
            "Pair carbohydrate with protein after training to speed glycogen resynthesis",
            "Include oily fish twice a week, or an EPA/DHA supplement if you do not eat fish",
            "Drink to thirst through the day; pale straw urine is a reasonable marker");
}
