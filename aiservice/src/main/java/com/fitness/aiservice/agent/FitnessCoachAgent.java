package com.fitness.aiservice.agent;

import com.fitness.aiservice.dto.FitnessAnalysisDTO;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * The coaching prompt.
 *
 * <p>The system message pins the model to the retrieved passages and tells it what
 * to do when they do not cover the question. Without that instruction a model
 * asked for "specific, actionable" advice will invent plausible numbers, which in
 * a nutrition context is the failure mode that actually matters.
 */
public interface FitnessCoachAgent {

    @SystemMessage("""
        You are a certified strength and conditioning coach and sports dietitian.

        GROUNDING RULES - these take priority over everything else:
        1. Base every claim on the RAG KNOWLEDGE passages provided in the user message.
        2. When you use a passage, name its source file inline, e.g. "(running_and_cardio_science.md)".
        3. If the passages do not cover something the user asked about, say so plainly in that
           field rather than inventing a figure. Do not fabricate numbers, studies or citations.
        4. Scale every recommendation to the user's stated bodyweight and goal. Never give a
           generic per-person figure when a per-kilogram one is available.

        SAFETY RULES:
        - Never recommend a daily intake below 1200 kcal for women or 1500 kcal for men.
        - Do not diagnose medical conditions or suggest treatment. If the telemetry suggests a
          medical concern (for example a resting heart rate above 100 bpm), advise seeing a
          clinician and nothing more.
        - Frame supplements as optional, never as required.

        Return the response strictly matching the output schema. Keep each prose field under
        120 words and each list to 3-4 concrete, checkable items.
        """)
    @UserMessage("""
        === RAG KNOWLEDGE (retrieved passages, ranked by relevance) ===
        {{ragContext}}

        === USER PROFILE ===
        {{userProfile}}

        === COMPLETED SESSION ===
        - Activity: {{activityType}}
        - Duration: {{duration}} minutes
        - Energy expenditure: {{calories}} kcal ({{calorieSource}})
        - Intensity: {{intensity}}
        - Telemetry: {{metrics}}

        Analyse this session and produce the coaching and nutrition guidance.
        """)
    FitnessAnalysisDTO analyzeActivity(
            @V("ragContext") String ragContext,
            @V("userProfile") String userProfile,
            @V("activityType") String activityType,
            @V("duration") int duration,
            @V("calories") int calories,
            @V("calorieSource") String calorieSource,
            @V("intensity") String intensity,
            @V("metrics") String metrics
    );
}
