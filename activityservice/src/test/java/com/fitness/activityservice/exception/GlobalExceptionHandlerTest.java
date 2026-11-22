package com.fitness.activityservice.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.activityservice.controller.ActivityController;
import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.service.ActivityService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Error contract for the activity API.
 *
 * <p>Every endpoint here requires the {@code X-User-ID} header the gateway stamps
 * on the request, so the missing-header case is the one clients hit most often
 * when calling a service port directly instead of going through the gateway.
 */
@WebMvcTest(ActivityController.class)
class GlobalExceptionHandlerTest {

    private static final String USER_HEADER = "X-User-ID";
    private static final String USER_ID = "kc-sub-123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ActivityService activityService;

    @Test
    @DisplayName("A missing X-User-ID is 400 and names the header")
    void missingUserHeader() throws Exception {
        mockMvc.perform(get("/api/activities"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Missing required header: X-User-ID"));
    }

    @Test
    @DisplayName("An unmatched path is 404, not 500")
    void unmatchedPathIs404() throws Exception {
        mockMvc.perform(get("/api/activities/nope/deeper/still").header(USER_HEADER, USER_ID))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("An unsupported content type is 415, not 500")
    void unsupportedMediaTypeIs415() throws Exception {
        mockMvc.perform(post("/api/activities")
                        .header(USER_HEADER, USER_ID)
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("nope"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("Validation reports every offending field at once")
    void validationReportsAllFields() throws Exception {
        ActivityRequest request = new ActivityRequest();
        // type is null, duration is null, heart rate is out of range.
        request.setAverageHeartRate(300);

        mockMvc.perform(post("/api/activities")
                        .header(USER_HEADER, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.fieldErrors.type").value("Activity type is required"))
                .andExpect(jsonPath("$.fieldErrors.duration").value("Duration is required"))
                .andExpect(jsonPath("$.fieldErrors.averageHeartRate")
                        .value("Average heart rate must be at most 230 bpm"));
    }

    @Test
    @DisplayName("A duplicate session is 409")
    void duplicateSessionIsConflict() throws Exception {
        given(activityService.trackActivity(anyString(), any()))
                .willThrow(new DuplicateActivityException("Already logged"));

        ActivityRequest request = new ActivityRequest();
        request.setType(ActivityType.RUNNING);
        request.setDuration(30);

        mockMvc.perform(post("/api/activities")
                        .header(USER_HEADER, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Already logged"));
    }

    @Test
    @DisplayName("A future startTime is rejected as 400, not 500")
    void illegalArgumentIsBadRequest() throws Exception {
        given(activityService.trackActivity(anyString(), any()))
                .willThrow(new IllegalArgumentException("startTime cannot be in the future"));

        ActivityRequest request = new ActivityRequest();
        request.setType(ActivityType.RUNNING);
        request.setDuration(30);

        mockMvc.perform(post("/api/activities")
                        .header(USER_HEADER, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("startTime cannot be in the future"));
    }

    @Test
    @DisplayName("An activity that does not belong to the caller is 404 in the ApiError shape")
    void notFoundShape() throws Exception {
        given(activityService.getActivityById(anyString(), anyString()))
                .willThrow(new ResourceNotFoundException("Activity not found: xyz"));

        mockMvc.perform(get("/api/activities/xyz").header(USER_HEADER, USER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.path").value("/api/activities/xyz"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("An unexpected failure is 500 with an opaque message")
    void unexpectedFailureIsOpaque() throws Exception {
        given(activityService.getLiveStats(anyString()))
                .willThrow(new RuntimeException("Communications link failure to mysql-activity-db:3306"));

        mockMvc.perform(get("/api/activities/stats").header(USER_HEADER, USER_ID))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }
}
