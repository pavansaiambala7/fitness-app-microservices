package com.fitness.aiservice.service;

import com.fitness.aiservice.agent.FitnessCoachAgent;
import com.fitness.aiservice.client.UserServiceClient;
import com.fitness.aiservice.dto.FitnessAnalysisDTO;
import com.fitness.aiservice.dto.UserProfileDTO;
import com.fitness.aiservice.model.Activity;
import com.fitness.aiservice.model.Recommendation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Generates a coaching recommendation for a completed activity.
 *
 * <p>Two paths produce a result. The primary one grounds a Gemini call in
 * retrieved knowledge. If that call fails - no API key, rate limit, timeout,
 * malformed JSON - the fallback path builds a recommendation from the same
 * retrieved passages plus deterministic sports-science formulas. The fallback is
 * labelled as such in {@code generatedBy} so the client never presents a formula
 * result as if a model wrote it.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ActivityAIService {

    private static final String SOURCE_AI = "GEMINI_RAG";
    private static final String SOURCE_FALLBACK = "RETRIEVAL_FALLBACK";

    private static final double DEFAULT_WEIGHT_KG = 70.0;

    private final FitnessCoachAgent fitnessCoachAgent;
    private final FitnessKnowledgeBaseService knowledgeBaseService;
    private final UserServiceClient userServiceClient;

    public Recommendation generateRecommendation(Activity activity) {
        log.info("Generating recommendation for activity {}", activity.getId());

        String ragContext = knowledgeBaseService.retrieveUnifiedContext(
                activity.getType(), activity.getDuration(), activity.getCaloriesBurned());

        Optional<UserProfileDTO> profile = userServiceClient.fetchProfile(activity.getUserId());

        try {
            FitnessAnalysisDTO analysis = fitnessCoachAgent.analyzeActivity(
                    ragContext,
                    profile.map(UserProfileDTO::toPromptSummary)
                            .orElse("No profile on file. Give population-level guidance and say so."),
                    activity.typeOrDefault(),
                    activity.durationOrDefault(),
                    activity.caloriesOrDefault(),
                    Boolean.TRUE.equals(activity.getCaloriesEstimated())
                            ? "estimated from MET and bodyweight"
                            : "reported by the user or device",
                    activity.getIntensity() != null ? activity.getIntensity() : "unknown",
                    describeMetrics(activity));

            return toRecommendation(activity, analysis, ragContext, profile.orElse(null));
        } catch (Exception e) {
            log.warn("AI generation failed for activity {} ({}); using retrieval fallback",
                    activity.getId(), e.toString());
            return buildFallback(activity, ragContext, profile.orElse(null));
        }
    }

    private Recommendation toRecommendation(Activity activity, FitnessAnalysisDTO analysis,
                                            String ragContext, UserProfileDTO profile) {
        StringBuilder prose = new StringBuilder();
        appendIfPresent(prose, "Overall", analysis.getOverallAnalysis());
        appendIfPresent(prose, "Pace & mechanics", analysis.getPaceAnalysis());
        appendIfPresent(prose, "Heart rate & exertion", analysis.getHeartRateAnalysis());
        appendIfPresent(prose, "Energy expenditure", analysis.getCalorieAnalysis());

        return Recommendation.builder()
                .activityId(activity.getId())
                .userId(activity.getUserId())
                .activityType(activity.getType())
                .duration(activity.durationOrDefault())
                .caloriesBurned(activity.caloriesOrDefault())
                .recommendation(prose.toString().trim())
                .dietGuidance(orElse(analysis.getDietGuidance(), () -> dietGuidance(activity, profile)))
                .hydrationPlan(orElse(analysis.getHydrationPlan(), () -> hydrationPlan(activity, profile)))
                .improvements(orElseList(analysis.getImprovements(), this::defaultImprovements))
                .suggestions(orElseList(analysis.getWorkoutSuggestions(), this::defaultSuggestions))
                .safety(orElseList(analysis.getSafetyGuidelines(), this::defaultSafety))
                .nutritionTips(orElseList(analysis.getNutritionTips(), this::defaultNutritionTips))
                .generatedBy(SOURCE_AI)
                .ragGrounded(knowledgeBaseService.isContextGrounded(ragContext))
                .createdAt(LocalDateTime.now())
                .build();
    }

    /**
     * Deterministic recommendation from the retrieved passages plus formulas. Every
     * accessor here is null-safe: this runs in the catch block of the AI path, and
     * an exception thrown from here would escape to the message listener and cause
     * the message to be redelivered forever.
     */
    private Recommendation buildFallback(Activity activity, String ragContext, UserProfileDTO profile) {
        String type = activity.typeOrDefault();
        int duration = activity.durationOrDefault();
        int calories = activity.caloriesOrDefault();

        String summary = String.format(
                "Session summary for %s: %d minutes, about %d kcal.%n%n"
                        + "This guidance was assembled from the indexed sports-science knowledge base "
                        + "because the AI coach was unavailable.%n%n%s",
                type, duration, calories, ragContext);

        return Recommendation.builder()
                .activityId(activity.getId())
                .userId(activity.getUserId())
                .activityType(activity.getType())
                .duration(duration)
                .caloriesBurned(calories)
                .recommendation(summary)
                .dietGuidance(dietGuidance(activity, profile))
                .hydrationPlan(hydrationPlan(activity, profile))
                .improvements(defaultImprovements())
                .suggestions(defaultSuggestions())
                .safety(defaultSafety())
                .nutritionTips(defaultNutritionTips())
                .generatedBy(SOURCE_FALLBACK)
                .ragGrounded(knowledgeBaseService.isContextGrounded(ragContext))
                .createdAt(LocalDateTime.now())
                .build();
    }

    /**
     * Post-session nutrition dosed per kilogram of bodyweight, which is how the
     * sports-nutrition literature expresses it. Falls back to a stated reference
     * bodyweight when no profile is available, and says which one it used.
     */
    private String dietGuidance(Activity activity, UserProfileDTO profile) {
        double weight = weightOf(profile);
        boolean personalised = profile != null && profile.getWeightKg() != null;

        // 0.3 g/kg of protein post-session is the dose shown to maximally stimulate
        // muscle protein synthesis; carbohydrate scales with the glycogen actually used.
        int protein = (int) Math.round(weight * 0.3);
        int carbs = (int) Math.round(Math.min(weight * 1.0, activity.caloriesOrDefault() * 0.15));

        return String.format(
                "Post-session nutrition (%s %.0f kg):%n"
                        + "- Protein: %d g of a fast-digesting source within about 60 minutes.%n"
                        + "- Carbohydrate: %d g to replace the glycogen used in this session.%n"
                        + "- Across the day: 1.6-2.2 g of protein per kg spread over 3-5 meals.",
                personalised ? "for your" : "assuming a reference bodyweight of",
                weight, protein, carbs);
    }

    /**
     * Sweat replacement. ACSM guidance is 1.25-1.5 L per kg of bodyweight lost;
     * without a scale reading we estimate loss from duration and intensity.
     */
    private String hydrationPlan(Activity activity, UserProfileDTO profile) {
        int duration = activity.durationOrDefault();
        boolean highIntensity = "HIGH".equalsIgnoreCase(activity.getIntensity());
        int sweatRateMlPerHour = highIntensity ? 1200 : 800;

        int lossMl = (int) Math.round(sweatRateMlPerHour * (duration / 60.0));
        int replaceMl = (int) Math.round(lossMl * 1.35);
        int sodiumMg = (int) Math.round(lossMl / 1000.0 * 1000);

        return String.format(
                "Rehydration:%n"
                        + "- Estimated sweat loss this session: about %d ml.%n"
                        + "- Drink roughly %d ml over the next 2-4 hours (replace ~135%% of losses).%n"
                        + "- Replace about %d mg of sodium alongside it, from food or an electrolyte drink.%n"
                        + "- Weigh yourself before and after training for a far more accurate figure.",
                lossMl, replaceMl, sodiumMg);
    }

    private double weightOf(UserProfileDTO profile) {
        if (profile != null && profile.getWeightKg() != null && profile.getWeightKg() > 0) {
            return profile.getWeightKg();
        }
        return DEFAULT_WEIGHT_KG;
    }

    private String describeMetrics(Activity activity) {
        List<String> parts = new ArrayList<>();
        if (activity.getAverageHeartRate() != null) {
            parts.add("average heart rate " + activity.getAverageHeartRate() + " bpm");
        }
        if (activity.getDistanceKm() != null) {
            parts.add("distance " + activity.getDistanceKm() + " km");
        }
        if (activity.getStepsCount() != null) {
            parts.add("steps " + activity.getStepsCount());
        }
        if (activity.getAdditionalMetrics() != null && !activity.getAdditionalMetrics().isEmpty()) {
            parts.add(activity.getAdditionalMetrics().toString());
        }
        return parts.isEmpty() ? "none recorded" : String.join(", ", parts);
    }

    private List<String> defaultImprovements() {
        return Arrays.asList(
                "Keep the bulk of easy sessions genuinely easy - conversational pace, not moderate",
                "Control the lowering phase of compound lifts over roughly three seconds",
                "Leave at least 48 hours before repeating a maximal-intensity session for the same muscles");
    }

    private List<String> defaultSuggestions() {
        return Arrays.asList(
                "Zone 2 recovery walk or easy swim, 25-30 minutes",
                "Hip and ankle mobility sequence, 15 minutes",
                "Anti-rotation core work: Pallof press and suitcase carries");
    }

    private List<String> defaultSafety() {
        return Arrays.asList(
                "Warm up for 8-10 minutes before heavy lifting or sprint work",
                "Track morning resting heart rate; a sustained rise suggests under-recovery",
                "Keep long static stretches away from maximal strength or power sessions");
    }

    private List<String> defaultNutritionTips() {
        return Arrays.asList(
                "Spread protein across the day rather than loading it into one meal",
                "Pair carbohydrate with protein after training to speed glycogen resynthesis",
                "Include oily fish twice a week, or an EPA/DHA supplement if you do not eat fish",
                "Drink to thirst through the day; pale straw urine is a reasonable marker");
    }

    private void appendIfPresent(StringBuilder sb, String label, String value) {
        if (value != null && !value.isBlank()) {
            sb.append(label).append(": ").append(value).append("\n\n");
        }
    }

    private String orElse(String value, java.util.function.Supplier<String> fallback) {
        return value != null && !value.isBlank() ? value : fallback.get();
    }

    private List<String> orElseList(List<String> value, java.util.function.Supplier<List<String>> fallback) {
        return value != null && !value.isEmpty() ? value : fallback.get();
    }
}
