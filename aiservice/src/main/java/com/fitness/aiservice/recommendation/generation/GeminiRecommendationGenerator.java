package com.fitness.aiservice.recommendation.generation;

import com.fitness.aiservice.client.UserProfile;
import com.fitness.aiservice.gemini.GeminiClient;
import com.fitness.aiservice.gemini.GeminiException;
import com.fitness.aiservice.recommendation.model.GeneratedBy;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Supplier;

/**
 * Grounded coaching from Gemini.
 *
 * <p>{@link #isAvailable()} is false without a real API key. The old code called the model
 * anyway with the placeholder key, waited for the 400, logged a warning and fell back - for
 * every single activity. Now no request is made at all.
 */
@Component
@Order(1)
public final class GeminiRecommendationGenerator implements RecommendationGenerator {

    /**
     * Pins the model to the retrieved passages and says what to do when they do not cover a
     * question. Without the instruction, a model asked for "specific, actionable" advice will
     * invent plausible numbers - in nutrition, the failure that matters most.
     */
    static final String SYSTEM_PROMPT = """
            You are a certified strength and conditioning coach and sports dietitian.

            GROUNDING RULES - these take priority over everything else:
            1. Base every claim on the RAG KNOWLEDGE passages provided in the user message.
            2. When you use a passage, name its source file inline, e.g. "(running_and_cardio_science.md)".
            3. If the passages do not cover something, say so plainly in that field rather than
               inventing a figure. Do not fabricate numbers, studies or citations.
            4. Scale every recommendation to the user's stated bodyweight and goal.

            SAFETY RULES:
            - Never recommend a daily intake below 1200 kcal for women or 1500 kcal for men.
            - Do not diagnose medical conditions or suggest treatment. If the telemetry suggests a
              medical concern (for example a resting heart rate above 100 bpm), advise seeing a
              clinician and nothing more.
            - Frame supplements as optional, never as required.

            Keep each prose field under 120 words and each list to 3-4 concrete, checkable items.
            """;

    private static final String USER_PROMPT = """
            === RAG KNOWLEDGE (retrieved passages, ranked by relevance) ===
            %s

            === USER PROFILE ===
            %s

            === COMPLETED SESSION ===
            - Activity: %s
            - Duration: %d minutes
            - Energy expenditure: %d kcal (%s)
            - Intensity: %s
            - Telemetry: %s

            Analyse this session and produce the coaching and nutrition guidance.
            """;

    /** Gemini's response schema (an OpenAPI subset) for {@link FitnessAnalysis}. */
    static final Map<String, Object> RESPONSE_SCHEMA = responseSchema();

    private final GeminiClient gemini;

    public GeminiRecommendationGenerator(GeminiClient gemini) {
        this.gemini = gemini;
    }

    @Override
    public boolean isAvailable() {
        return gemini.isConfigured();
    }

    @Override
    public RecommendationDraft generate(CoachingContext context) throws GenerationException {
        String userPrompt = USER_PROMPT.formatted(
                context.ragContext(),
                context.profile().map(UserProfile::toPromptSummary).orElse(UserProfile.NO_PROFILE),
                context.activityType(),
                context.durationMinutes(),
                context.caloriesBurned(),
                context.activity().caloriesEstimated()
                        ? "estimated (" + context.activity().calorieMethod() + ")"
                        : "reported by the user or device",
                context.activity().intensity() != null ? context.activity().intensity() : "unknown",
                context.describeTelemetry());

        FitnessAnalysis analysis;
        try {
            analysis = gemini.generate(SYSTEM_PROMPT, userPrompt, RESPONSE_SCHEMA, FitnessAnalysis.class);
        } catch (GeminiException e) {
            throw new GenerationException("Gemini generation failed: " + e.getMessage(), e);
        }

        StringJoiner summary = new StringJoiner("\n\n");
        appendIfPresent(summary, "Overall", analysis.overallAnalysis());
        appendIfPresent(summary, "Pace & mechanics", analysis.paceAnalysis());
        appendIfPresent(summary, "Heart rate & exertion", analysis.heartRateAnalysis());
        appendIfPresent(summary, "Energy expenditure", analysis.calorieAnalysis());

        return new RecommendationDraft(summary.toString(),
                orElse(analysis.dietGuidance(), () -> CoachingFormulas.dietGuidance(context)),
                orElse(analysis.hydrationPlan(), () -> CoachingFormulas.hydrationPlan(context)),
                orElse(analysis.improvements(), CoachingFormulas.IMPROVEMENTS),
                orElse(analysis.workoutSuggestions(), CoachingFormulas.SUGGESTIONS),
                orElse(analysis.safetyGuidelines(), CoachingFormulas.SAFETY),
                orElse(analysis.nutritionTips(), CoachingFormulas.NUTRITION_TIPS),
                GeneratedBy.GEMINI_RAG);
    }

    /** The JSON shape requested from the model. A record: Jackson binds it by constructor. */
    record FitnessAnalysis(String overallAnalysis, String paceAnalysis, String heartRateAnalysis,
                           String calorieAnalysis, String dietGuidance, String hydrationPlan,
                           List<String> improvements, List<String> workoutSuggestions,
                           List<String> safetyGuidelines, List<String> nutritionTips) {
    }

    private static Map<String, Object> responseSchema() {
        Map<String, Object> text = Map.of("type", "STRING");
        Map<String, Object> list = Map.of("type", "ARRAY", "items", Map.of("type", "STRING"));
        Map<String, Object> properties = new LinkedHashMap<>(); // keeps the order the model sees
        properties.put("overallAnalysis", text);
        properties.put("paceAnalysis", text);
        properties.put("heartRateAnalysis", text);
        properties.put("calorieAnalysis", text);
        properties.put("dietGuidance", text);
        properties.put("hydrationPlan", text);
        properties.put("improvements", list);
        properties.put("workoutSuggestions", list);
        properties.put("safetyGuidelines", list);
        properties.put("nutritionTips", list);
        return Map.of("type", "OBJECT", "properties", properties,
                "required", List.of("overallAnalysis", "dietGuidance", "improvements"));
    }

    private static void appendIfPresent(StringJoiner joiner, String label, String value) {
        if (value != null && !value.isBlank()) {
            joiner.add(label + ": " + value);
        }
    }

    private static String orElse(String value, Supplier<String> fallback) {
        return value != null && !value.isBlank() ? value : fallback.get();
    }

    private static List<String> orElse(List<String> value, List<String> fallback) {
        return value != null && !value.isEmpty() ? value : fallback;
    }
}
