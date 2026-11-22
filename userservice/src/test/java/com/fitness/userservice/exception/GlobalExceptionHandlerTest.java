package com.fitness.userservice.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.userservice.controller.UserController;
import com.fitness.userservice.dto.RegisterRequest;
import com.fitness.userservice.service.UserService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pins the error contract end to end through the real MVC stack.
 *
 * <p>The status-code cases matter most. A bare {@code @RestControllerAdvice} with
 * a catch-all {@code @ExceptionHandler(Exception.class)} silently converts the
 * framework's 404, 405 and 415 into 500, because the advice resolver runs ahead
 * of {@code DefaultHandlerExceptionResolver} and {@code Exception} matches
 * everything. Extending {@code ResponseEntityExceptionHandler} is what keeps
 * those correct, and nothing else in the build would catch a regression.
 */
@WebMvcTest(UserController.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UserService userService;

    @Test
    @DisplayName("An unmatched path is 404, not 500")
    void unmatchedPathIs404() throws Exception {
        mockMvc.perform(get("/api/users/does/not/exist/at/all"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("The wrong HTTP method is 405, not 500")
    void wrongMethodIs405() throws Exception {
        // /api/users/me is mapped for GET and PUT only. Note that GET on a POST-only
        // path such as /api/users/register would NOT be a 405 here: the GET mapping
        // for /api/users/{userId} matches it and treats "register" as a user id.
        mockMvc.perform(delete("/api/users/me"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.path").value("/api/users/me"));
    }

    @Test
    @DisplayName("An unsupported content type is 415, not 500")
    void unsupportedMediaTypeIs415() throws Exception {
        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("not json"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    @DisplayName("A validation failure is 400 and names the offending fields")
    void validationFailureListsFields() throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setEmail("not-an-email");

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.fieldErrors.email").value("Invalid email format"));
    }

    @Test
    @DisplayName("Malformed JSON is 400, not 500")
    void malformedJsonIs400() throws Exception {
        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ this is not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A missing required header is 400 and names the header")
    void missingHeaderNamesTheHeader() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required header: X-User-ID"));
    }

    @Test
    @DisplayName("A domain not-found is 404 in the ApiError shape")
    void domainNotFound() throws Exception {
        given(userService.getUserProfile(anyString()))
                .willThrow(new ResourceNotFoundException("User not found: abc"));

        mockMvc.perform(get("/api/users/abc"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("User not found: abc"))
                .andExpect(jsonPath("$.path").value("/api/users/abc"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    @DisplayName("A conflict is 409")
    void duplicateIsConflict() throws Exception {
        given(userService.register(any()))
                .willThrow(new DuplicateResourceException("Email already registered"));

        RegisterRequest request = new RegisterRequest();
        request.setEmail("taken@example.com");
        request.setPassword("password123");

        mockMvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("An unexpected failure is 500 with an opaque message - internals never leak")
    void unexpectedFailureIsOpaque() throws Exception {
        given(userService.getUserProfile(anyString()))
                .willThrow(new IllegalStateException(
                        "jdbc:postgresql://db-prod-7:5432 connection pool exhausted"));

        mockMvc.perform(get("/api/users/abc"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                // The connection string must not reach the client.
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("jdbc:"))));
    }

    @Test
    @DisplayName("Every error carries the same ApiError shape")
    void consistentShape() throws Exception {
        given(userService.getUserProfile(anyString()))
                .willThrow(new ResourceNotFoundException("nope"));

        mockMvc.perform(get("/api/users/abc"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").exists())
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").exists())
                // Null fields are omitted rather than serialised as null.
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }
}
