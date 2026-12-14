package com.fitness.activityservice.web;

import com.fitness.activityservice.csv.ActivityCsvService;
import com.fitness.activityservice.dto.ActivityFilter;
import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.dto.Responses.ActivityResponse;
import com.fitness.activityservice.dto.Responses.ActivityStats;
import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.CalorieMethod;
import com.fitness.activityservice.model.Intensity;
import com.fitness.activityservice.service.ActivityQueryService;
import com.fitness.activityservice.service.ActivityService;
import com.fitness.activityservice.service.ActivityStatsService;
import com.fitness.common.web.PageResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ActivityController.class)
@MockitoBean(types = {ActivityService.class, ActivityQueryService.class, ActivityStatsService.class,
        ActivityCsvService.class})
class ActivityControllerTest {

    private final MockMvc mvc;
    private final ActivityService commands;
    private final ActivityQueryService queries;
    private final ActivityStatsService stats;

    ActivityControllerTest(MockMvc mvc, ActivityService commands, ActivityQueryService queries,
                           ActivityStatsService stats) {
        this.mvc = mvc;
        this.commands = commands;
        this.queries = queries;
        this.stats = stats;
    }

    private static RequestPostProcessor user() {
        return jwt().jwt(token -> token.subject("u-1"));
    }

    private static ActivityResponse response(String id) {
        return new ActivityResponse(id, "u-1", ActivityType.RUNNING, 30, 412, true, CalorieMethod.MET,
                Intensity.MODERATE, null, null, 5.0, LocalDateTime.parse("2026-03-15T07:00:00"), Map.of(),
                List.of(), 0.0, 0, Instant.EPOCH, Instant.EPOCH);
    }

    @Test
    @DisplayName("POST returns 201 with a Location header and ETag")
    void create() throws Exception {
        given(commands.track(eq("u-1"), any())).willReturn(response("a-1"));

        mvc.perform(post("/api/activities").with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"running\",\"duration\":30,\"distanceKm\":5}"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/api/activities/a-1"))
                .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
                .andExpect(jsonPath("$.duration").value(30))
                .andExpect(jsonPath("$.caloriesEstimated").value(true));
    }

    @Test
    @DisplayName("On create, type and duration are required (OnCreate group)")
    void createRequiresTypeAndDuration() throws Exception {
        mvc.perform(post("/api/activities").with(user())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.type").value("Activity type is required"))
                .andExpect(jsonPath("$.fieldErrors.duration").value("Duration is required"));

        verify(commands, never()).track(any(), any());
    }

    @Test
    @DisplayName("On update, the same fields are optional (OnUpdate group) but ranges still apply")
    void updateMakesFieldsOptional() throws Exception {
        given(commands.update(eq("u-1"), eq("a-1"), any(ActivityRequest.class), eq("\"0\"")))
                .willReturn(response("a-1"));

        mvc.perform(put("/api/activities/a-1").with(user()).header(HttpHeaders.IF_MATCH, "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"stepsCount\": 4000}"))
                .andExpect(status().isOk());

        mvc.perform(put("/api/activities/a-1").with(user())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"duration\": 5000}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.duration").value("Duration cannot exceed 24 hours"));
    }

    @Test
    @DisplayName("Cross-field rules: no distance for yoga, no sets for running")
    void crossFieldRules() throws Exception {
        mvc.perform(post("/api/activities").with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"YOGA\",\"duration\":60,\"distanceKm\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.distanceKm").value("A distance does not apply to YOGA"));

        mvc.perform(post("/api/activities").with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"RUNNING","duration":30,
                                 "sets":[{"exerciseId":1,"setNumber":1,"reps":5}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.sets").value("Exercise sets do not apply to RUNNING"));
    }

    @Test
    @DisplayName("Each set in the list is validated too (List<@Valid ...>)")
    void nestedValidation() throws Exception {
        mvc.perform(post("/api/activities").with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"WEIGHT_TRAINING","duration":45,
                                 "sets":[{"exerciseId":1,"setNumber":1,"reps":0}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['sets[0].reps']").exists());
    }

    @Test
    @DisplayName("A start time in the future is rejected with an interpolated message")
    void futureStartTime() throws Exception {
        mvc.perform(post("/api/activities").with(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"RUNNING\",\"duration\":30,\"startTime\":\"%s\"}"
                                .formatted(LocalDateTime.now().plusDays(1).withNano(0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.startTime")
                        .value("Start time cannot be more than 5 minutes in the future"));
    }

    @Test
    @DisplayName("Query-parameter enums bind case-insensitively into the filter record")
    void filterBinding() throws Exception {
        given(queries.list(eq("u-1"), any(), anyInt(), anyInt())).willReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mvc.perform(get("/api/activities").with(user())
                        .param("type", "running").param("intensity", "high").param("from", "2026-01-01"))
                .andExpect(status().isOk());

        verify(queries).list("u-1", new ActivityFilter(ActivityType.RUNNING, Intensity.HIGH,
                java.time.LocalDate.of(2026, 1, 1), null), 0, 20);
    }

    @Test
    @DisplayName("Unchanged stats are answered with 304 and no body")
    void statsEtag() throws Exception {
        given(stats.liveStats("u-1")).willReturn(new ActivityStats(3, 900, 90, 2, 4, 300, 30, 300, 900, 4000,
                2500, 0.12, List.of(), Map.of()));

        MvcResult first = mvc.perform(get("/api/activities/stats").with(user()))
                .andExpect(status().isOk())
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn();
        String etag = first.getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(get("/api/activities/stats").with(user()).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
    }

    @Test
    @DisplayName("Without a token nothing is reachable")
    void unauthenticated() throws Exception {
        mvc.perform(get("/api/activities")).andExpect(status().isUnauthorized());
    }
}
