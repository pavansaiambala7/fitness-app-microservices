package com.fitness.common.testapp;

import com.fitness.common.security.TokenIssuer;
import com.fitness.common.web.RequestContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The error and security contract every service inherits from {@code fitness-common},
 * pinned once here through the real MVC and Spring Security stack.
 *
 * <p>Most tests use the {@code jwt()} post-processor, which installs an already-validated token
 * in the security context. The {@code RealTokens} group sends genuinely signed tokens through
 * the HS256 decoder instead, to prove the validation itself.
 */
@WebMvcTest(ProbeController.class)
class WebContractTest {

    private final MockMvc mvc;
    private final TokenIssuer tokenIssuer;

    /** Injected through the constructor (see junit-platform.properties), like production beans. */
    WebContractTest(MockMvc mvc, TokenIssuer tokenIssuer) {
        this.mvc = mvc;
        this.tokenIssuer = tokenIssuer;
    }

    private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, String... roles) {
        return request.with(jwt()
                .jwt(token -> token.subject("user-1").claim("email", "ada@example.com").claim("firstName", "Ada"))
                // <GrantedAuthority> widens the element type: a List<SimpleGrantedAuthority> is
                // not a Collection<GrantedAuthority>, because Java generics are invariant.
                .authorities(java.util.Arrays.stream(roles)
                        .<org.springframework.security.core.GrantedAuthority>map(role ->
                                new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role))
                        .toList()));
    }

    @Nested
    @DisplayName("Real signed tokens through the HS256 decoder")
    class RealTokens {

        private static final String TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1uZXZlci11c2Utb3V0c2lkZS10ZXN0cy0wMTIzNDU2Nzg5";

        private String token(TokenIssuer issuer, java.time.Duration ttl) {
            return issuer.issue("user-7", java.util.List.of("USER"),
                    java.util.Map.of("email", "grace@example.com", "firstName", "Grace"), ttl).value();
        }

        /** An issuer with the same key but a different issuer name, clock or key. */
        private TokenIssuer issuer(String secret, String issuerName, java.time.Clock clock) {
            javax.crypto.SecretKey key = new javax.crypto.spec.SecretKeySpec(
                    java.util.Base64.getDecoder().decode(secret), "HmacSHA256");
            return new TokenIssuer(new org.springframework.security.oauth2.jwt.NimbusJwtEncoder(
                    new com.nimbusds.jose.jwk.source.ImmutableSecret<>(key)), issuerName, clock);
        }

        @Test
        @DisplayName("A token signed with the shared secret is accepted and its claims reach @CurrentUser")
        void validToken() throws Exception {
            mvc.perform(get("/api/probe/me").header("Authorization", "Bearer " + token(tokenIssuer, java.time.Duration.ofMinutes(5))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value("user-7"))
                    .andExpect(jsonPath("$.firstName").value("Grace"))
                    .andExpect(jsonPath("$.roles").value(containsInAnyOrder("USER")));
        }

        @Test
        @DisplayName("A token signed with another key is rejected")
        void wrongKey() throws Exception {
            String forged = token(issuer("ZXZpbC1zZWNyZXQtdGhhdC1pcy1hbHNvLWxvbmctZW5vdWdoLTEyMzQ1Ng==",
                    "fitness-platform", java.time.Clock.systemUTC()), java.time.Duration.ofMinutes(5));
            mvc.perform(get("/api/probe/me").header("Authorization", "Bearer " + forged))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("An expired token is rejected")
        void expired() throws Exception {
            java.time.Clock anHourAgo = java.time.Clock.offset(java.time.Clock.systemUTC(), java.time.Duration.ofHours(-1));
            String stale = token(issuer(TEST_SECRET, "fitness-platform", anHourAgo), java.time.Duration.ofMinutes(5));
            mvc.perform(get("/api/probe/me").header("Authorization", "Bearer " + stale))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", containsString("invalid_token")));
        }

        @Test
        @DisplayName("A token from another issuer is rejected")
        void wrongIssuer() throws Exception {
            String foreign = token(issuer(TEST_SECRET, "someone-else", java.time.Clock.systemUTC()),
                    java.time.Duration.ofMinutes(5));
            mvc.perform(get("/api/probe/me").header("Authorization", "Bearer " + foreign))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("An unsigned token (alg: none) is rejected")
        void unsigned() throws Exception {
            java.util.Base64.Encoder b64 = java.util.Base64.getUrlEncoder().withoutPadding();
            String header = b64.encodeToString("{\"alg\":\"none\"}".getBytes());
            String payload = b64.encodeToString("{\"sub\":\"admin\",\"iss\":\"fitness-platform\",\"roles\":[\"ADMIN\"]}".getBytes());
            mvc.perform(get("/api/probe/admin").header("Authorization", "Bearer " + header + "." + payload + "."))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Configured public paths need no token")
        void publicPath() throws Exception {
            mvc.perform(get("/api/probe/public")).andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("Security")
    class Security {

        @Test
        @DisplayName("No token is 401 with a problem body and a WWW-Authenticate header")
        void unauthenticated() throws Exception {
            mvc.perform(get("/api/probe/me"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
        }

        @Test
        @DisplayName("@CurrentUser resolves the caller from the validated JWT")
        void currentUser() throws Exception {
            mvc.perform(asUser(get("/api/probe/me"), "USER"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value("user-1"))
                    .andExpect(jsonPath("$.email").value("ada@example.com"))
                    .andExpect(jsonPath("$.roles").value(containsInAnyOrder("USER")));
        }

        @Test
        @DisplayName("@PreAuthorize denies a non-admin with 403, not 500")
        void methodSecurityDenies() throws Exception {
            mvc.perform(asUser(get("/api/probe/admin"), "USER"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }

        @Test
        @DisplayName("@PreAuthorize admits an admin")
        void methodSecurityAllows() throws Exception {
            mvc.perform(asUser(get("/api/probe/admin"), "ADMIN"))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("Framework status codes survive the catch-all handler")
    class FrameworkErrors {

        @Test
        @DisplayName("Unmatched path is 404")
        void notFound() throws Exception {
            mvc.perform(asUser(get("/api/probe/nothing/here"), "USER"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"));
        }

        @Test
        @DisplayName("Wrong verb is 405")
        void methodNotAllowed() throws Exception {
            mvc.perform(asUser(delete("/api/probe/me"), "USER"))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.status").value(405));
        }

        @Test
        @DisplayName("Wrong content type is 415")
        void unsupportedMediaType() throws Exception {
            mvc.perform(asUser(post("/api/probe/echo"), "USER")
                            .contentType(MediaType.TEXT_PLAIN).content("hi"))
                    .andExpect(status().isUnsupportedMediaType());
        }

        @Test
        @DisplayName("Malformed JSON is 400")
        void malformedJson() throws Exception {
            mvc.perform(asUser(post("/api/probe/echo"), "USER")
                            .contentType(MediaType.APPLICATION_JSON).content("{ nope"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("Validation")
    class Validation {

        @Test
        @DisplayName("@Valid body failures list every field")
        void bodyValidation() throws Exception {
            mvc.perform(asUser(post("/api/probe/echo"), "USER")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"\",\"email\":\"nope\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors.name").value("name is required"))
                    .andExpect(jsonPath("$.fieldErrors.email").value("email must be valid"));
        }

        @Test
        @DisplayName("A constraint on a @RequestParam is enforced without @Validated")
        void parameterValidation() throws Exception {
            mvc.perform(asUser(get("/api/probe/page").param("size", "1000"), "USER"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.size").value("size must be at most 100"));
        }
    }

    @Nested
    @DisplayName("Domain errors")
    class DomainErrors {

        @Test
        @DisplayName("ResourceNotFoundException is a full RFC 7807 problem")
        void problemShape() throws Exception {
            mvc.perform(asUser(get("/api/probe/missing"), "USER").header(RequestContext.REQUEST_ID_HEADER, "req-abcdef12"))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.type").value("https://fitness.local/problems/resource-not-found"))
                    .andExpect(jsonPath("$.title").value("Resource not found"))
                    .andExpect(jsonPath("$.detail").value("Thing not found: 9"))
                    .andExpect(jsonPath("$.instance").value("/api/probe/missing"))
                    .andExpect(jsonPath("$.resource").value("Thing"))
                    .andExpect(jsonPath("$.requestId").value("req-abcdef12"))
                    .andExpect(jsonPath("$.timestamp").exists());
        }

        @Test
        @DisplayName("A stale If-Match is 412 and reports the current version")
        void preconditionFailed() throws Exception {
            mvc.perform(asUser(get("/api/probe/stale"), "USER"))
                    .andExpect(status().isPreconditionFailed())
                    .andExpect(jsonPath("$.currentVersion").value(4));
        }

        @Test
        @DisplayName("An optimistic-lock conflict is 409")
        void optimisticLock() throws Exception {
            mvc.perform(asUser(get("/api/probe/race"), "USER"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("CONCURRENT_MODIFICATION"));
        }

        @Test
        @DisplayName("An unexpected failure is 500 and never leaks internals")
        void opaqueServerError() throws Exception {
            mvc.perform(asUser(get("/api/probe/boom"), "USER"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.detail").value("An unexpected error occurred."))
                    .andExpect(jsonPath("$.detail").value(not(containsString("jdbc"))));
        }
    }

    @Nested
    @DisplayName("Correlation id")
    class Correlation {

        @Test
        @DisplayName("Generated when absent and echoed on the response")
        void generated() throws Exception {
            mvc.perform(asUser(get("/api/probe/me"), "USER"))
                    .andExpect(header().exists(RequestContext.REQUEST_ID_HEADER));
        }

        @Test
        @DisplayName("A well-formed inbound id is kept")
        void propagated() throws Exception {
            mvc.perform(asUser(get("/api/probe/me"), "USER").header(RequestContext.REQUEST_ID_HEADER, "gateway-1234abcd"))
                    .andExpect(header().string(RequestContext.REQUEST_ID_HEADER, "gateway-1234abcd"));
        }

        @Test
        @DisplayName("An inbound id that could inject log lines is replaced")
        void rejectsUnsafeId() throws Exception {
            mvc.perform(asUser(get("/api/probe/me"), "USER")
                            .header(RequestContext.REQUEST_ID_HEADER, "evil\nINFO forged log line"))
                    .andExpect(header().string(RequestContext.REQUEST_ID_HEADER, not(containsString("evil"))));
        }
    }
}
