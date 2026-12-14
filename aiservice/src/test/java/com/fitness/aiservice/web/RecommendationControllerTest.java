package com.fitness.aiservice.web;

import com.fitness.aiservice.config.AiProperties;
import com.fitness.aiservice.rag.FitnessKnowledgeBaseService;
import com.fitness.aiservice.recommendation.PendingRecommendations;
import com.fitness.aiservice.recommendation.RecommendationCreatedEvent;
import com.fitness.aiservice.recommendation.RecommendationResponse;
import com.fitness.aiservice.recommendation.RecommendationService;
import com.fitness.aiservice.recommendation.model.GeneratedBy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice with the real {@link PendingRecommendations} registry, so the long poll is tested
 * end to end: the request is parked, completed from "another thread" by the created event, and
 * written by MockMvc's async dispatch.
 */
@WebMvcTest({RecommendationController.class, KnowledgeBaseController.class})
@Import(PendingRecommendations.class)
@EnableConfigurationProperties(AiProperties.class)
@MockitoBean(types = {RecommendationService.class, FitnessKnowledgeBaseService.class})
class RecommendationControllerTest {

    private final MockMvc mvc;
    private final RecommendationService recommendations;
    private final FitnessKnowledgeBaseService knowledgeBase;
    private final PendingRecommendations pending;

    RecommendationControllerTest(MockMvc mvc, RecommendationService recommendations,
                                 FitnessKnowledgeBaseService knowledgeBase, PendingRecommendations pending) {
        this.mvc = mvc;
        this.recommendations = recommendations;
        this.knowledgeBase = knowledgeBase;
        this.pending = pending;
    }

    private static RecommendationResponse recommendation(String activityId) {
        return new RecommendationResponse("r-1", activityId, "u-1", "RUNNING", 30, 400, "Good run", "Eat", "Drink",
                List.of("i"), List.of("s"), List.of("safe"), List.of("n"), GeneratedBy.RETRIEVAL_FALLBACK, true,
                Instant.EPOCH);
    }

    @Test
    @DisplayName("An existing recommendation is returned with 200")
    void found() throws Exception {
        given(recommendations.forActivity("u-1", "a-1")).willReturn(Optional.of(recommendation("a-1")));

        MvcResult started = mvc.perform(get("/api/recommendations/activity/a-1").with(jwt().jwt(j -> j.subject("u-1"))))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recommendation").value("Good run"))
                .andExpect(jsonPath("$.generatedBy").value("RETRIEVAL_FALLBACK"));
    }

    @Test
    @DisplayName("Without waiting, a missing recommendation is 202 Pending")
    void pendingWithoutWait() throws Exception {
        given(recommendations.forActivity("u-1", "a-2")).willReturn(Optional.empty());

        MvcResult started = mvc.perform(get("/api/recommendations/activity/a-2").with(jwt().jwt(j -> j.subject("u-1"))))
                .andReturn();
        mvc.perform(asyncDispatch(started))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    @DisplayName("A long poll is completed by the created event")
    void longPollCompletes() throws Exception {
        given(recommendations.forActivity("u-1", "a-3")).willReturn(Optional.empty());

        MvcResult started = mvc.perform(get("/api/recommendations/activity/a-3").param("waitSeconds", "20")
                        .with(jwt().jwt(j -> j.subject("u-1"))))
                .andExpect(request().asyncStarted())
                .andReturn();

        // What the AI listener triggers after committing the new recommendation.
        pending.onCreated(new RecommendationCreatedEvent(recommendation("a-3")));

        mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activityId").value("a-3"));
    }

    @Test
    @DisplayName("Another user's recommendation does not complete your long poll")
    void longPollIsScopedToTheUser() throws Exception {
        given(recommendations.forActivity("u-1", "a-4")).willReturn(Optional.empty());

        MvcResult started = mvc.perform(get("/api/recommendations/activity/a-4").param("waitSeconds", "20")
                        .with(jwt().jwt(j -> j.subject("u-1"))))
                .andReturn();

        // Same activity id, different owner: must not be delivered to u-1's request.
        RecommendationResponse someoneElses = new RecommendationResponse("r-9", "a-4", "u-OTHER", "RUNNING", 30, 400,
                "x", null, null, List.of(), List.of(), List.of(), List.of(), GeneratedBy.GEMINI_RAG, true, Instant.EPOCH);
        pending.onCreated(new RecommendationCreatedEvent(someoneElses));
        pending.onCreated(new RecommendationCreatedEvent(recommendation("a-4")));

        // Had the first event completed the request, this would be u-OTHER's recommendation.
        mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("u-1"));
    }

    @Test
    @DisplayName("waitSeconds is bounded")
    void waitBound() throws Exception {
        mvc.perform(get("/api/recommendations/activity/a-5").param("waitSeconds", "600")
                        .with(jwt().jwt(j -> j.subject("u-1"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.waitSeconds").value("waitSeconds must be at most 30"));
    }

    @Test
    @DisplayName("Reindexing is for administrators only")
    void reindexRequiresAdmin() throws Exception {
        mvc.perform(post("/api/recommendations/rag/reindex").with(jwt().jwt(j -> j.subject("u-1"))))
                .andExpect(status().isForbidden());
        verify(knowledgeBase, never()).ingestKnowledgeBase();

        mvc.perform(post("/api/recommendations/rag/reindex").with(jwt().jwt(j -> j.subject("admin"))
                        .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test
    @DisplayName("Query validation rejects an empty query")
    void queryValidation() throws Exception {
        mvc.perform(post("/api/recommendations/rag/query").with(jwt())
                        .contentType("application/json").content("{\"query\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.query").value("Query text is required"));
    }
}
