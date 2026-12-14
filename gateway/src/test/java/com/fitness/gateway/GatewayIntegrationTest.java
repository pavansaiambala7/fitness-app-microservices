package com.fitness.gateway;

import com.fitness.common.security.TokenIssuer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The gateway's own behaviour: security, CORS, rate limiting and error mapping. Discovery is
 * off, so no upstream instance exists - a request that gets past the gateway's checks therefore
 * ends in 503, which is itself the proof that it got past them.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GatewayIntegrationTest {

    private final MockMvc mvc;
    private final TokenIssuer tokens;

    GatewayIntegrationTest(MockMvc mvc, TokenIssuer tokens) {
        this.mvc = mvc;
        this.tokens = tokens;
    }

    private String bearer(String userId) {
        return "Bearer " + tokens.issue(userId, List.of("USER"), Map.of(), Duration.ofMinutes(5)).value();
    }

    @Test
    @DisplayName("Without a token a protected route is 401, and nothing is proxied")
    void unauthenticated() throws Exception {
        mvc.perform(get("/api/activities"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("With a valid token the request is routed; no instance available means 503, not 500")
    void routedButUpstreamDown() throws Exception {
        mvc.perform(get("/api/activities").header(HttpHeaders.AUTHORIZATION, bearer("u-route")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().exists("X-RateLimit-Remaining"));
    }

    @Test
    @DisplayName("Login needs no token, and is limited per client IP")
    void loginIsPublicAndRateLimited() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}")
                            .with(request -> {
                                request.setRemoteAddr("203.0.113.7");
                                return request;
                            }))
                    .andExpect(status().isServiceUnavailable()); // past security and the limiter
        }
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.7");
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));

        // Another IP has its own budget.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.9");
                            return request;
                        }))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    @DisplayName("A CORS preflight from the dashboard's origin is answered without a token")
    void corsPreflight() throws Exception {
        mvc.perform(options("/api/activities")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("POST")));
    }

    @Test
    @DisplayName("A preflight from an unknown origin is refused")
    void corsRejectsOtherOrigins() throws Exception {
        mvc.perform(options("/api/activities")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Every response carries a correlation id")
    void correlationId() throws Exception {
        mvc.perform(get("/api/activities")).andExpect(header().exists("X-Request-ID"));
    }
}
