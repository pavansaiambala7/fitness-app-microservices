package com.fitness.userservice.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The target user journey's first steps, through the real filter chain, the real HS256
 * decoder, BCrypt and PostgreSQL: sign up, sign in, complete the profile.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class AuthFlowIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private final MockMvc mvc;
    private final ObjectMapper json;

    AuthFlowIntegrationTest(MockMvc mvc, ObjectMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    private String body(Object... keyValues) throws Exception {
        var node = json.createObjectNode();
        for (int i = 0; i < keyValues.length; i += 2) {
            node.putPOJO((String) keyValues[i], keyValues[i + 1]);
        }
        return json.writeValueAsString(node);
    }

    private JsonNode postJson(String path, String content, int expectedStatus) throws Exception {
        String response = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                        .contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    @Test
    @DisplayName("Sign up -> sign in -> read and complete the profile with the issued token")
    void journey() throws Exception {
        String email = "runner-" + UUID.randomUUID() + "@example.com";

        JsonNode registered = postJson("/api/auth/register", body("email", email, "password", "tempo4ever",
                "firstName", "Ada"), 201);
        String userId = registered.at("/user/id").asText();
        org.assertj.core.api.Assertions.assertThat(registered.at("/user/profileComplete").asBoolean()).isFalse();

        String token = postJson("/api/auth/login", body("email", email.toUpperCase(), "password", "tempo4ever"), 200)
                .get("token").asText();

        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("USER"));

        mvc.perform(put("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("dateOfBirth", "1990-05-01", "gender", "FEMALE", "weightKg", 62.0,
                                "heightCm", 168.0, "fitnessGoal", "ENDURANCE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileComplete").value(true))
                .andExpect(jsonPath("$.nutritionTargets.dailyCalorieGoal").isNumber());
    }

    @Test
    @DisplayName("A wrong password is 401 with a message that does not say which part was wrong")
    void wrongPassword() throws Exception {
        String email = "w-" + UUID.randomUUID() + "@example.com";
        postJson("/api/auth/register", body("email", email, "password", "right-pass1"), 201);

        JsonNode problem = postJson("/api/auth/login", body("email", email, "password", "wrong-pass1"), 401);
        org.assertj.core.api.Assertions.assertThat(problem.get("detail").asText()).isEqualTo("Invalid email or password.");
    }

    @Test
    @DisplayName("Registering the same email twice, in any case, is 409")
    void duplicate() throws Exception {
        String email = "dup-" + UUID.randomUUID() + "@example.com";
        postJson("/api/auth/register", body("email", email, "password", "first-pass1"), 201);
        postJson("/api/auth/register", body("email", email.toUpperCase(), "password", "second-pass1"), 409);
    }

    @Test
    @DisplayName("Weak passwords and bad emails are rejected per field")
    void validation() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(body("email", "not-an-email", "password", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").value("Email must be a valid address"))
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    @DisplayName("Protected endpoints reject a missing or forged token")
    void protectedEndpoints() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
    }
}
