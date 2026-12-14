package com.fitness.userservice.web;

import com.fitness.common.error.PreconditionFailedException;
import com.fitness.common.error.ResourceNotFoundException;
import com.fitness.common.web.PageResponse;
import com.fitness.userservice.dto.Responses.NutritionTargets;
import com.fitness.userservice.dto.Responses.UserResponse;
import com.fitness.userservice.dto.UpdateProfileRequest;
import com.fitness.userservice.model.ActivityLevel;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.UserRole;
import com.fitness.userservice.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web slice: controllers, the MVC infrastructure, the shared error contract and Spring
 * Security, with the service mocked. No database, no network.
 */
@WebMvcTest({UserController.class, AdminController.class})
@MockitoBean(types = UserService.class)
class UserControllerTest {

    private final MockMvc mvc;
    private final UserService userService;

    /**
     * Both arrive through the constructor. {@code @MockitoBean(types = ...)} on the class
     * replaces the UserService bean with a Mockito mock, and that mock is what is injected.
     */
    UserControllerTest(MockMvc mvc, UserService userService) {
        this.mvc = mvc;
        this.userService = userService;
    }

    private static RequestPostProcessor user(String subject, String... roles) {
        List<GrantedAuthority> authorities = Arrays.stream(roles)
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        return jwt().jwt(token -> token.subject(subject).claim("email", subject + "@example.com"))
                .authorities(authorities);
    }

    private static UserResponse profile(String id, long version) {
        return new UserResponse(id, id + "@example.com", "Ada", "Lovelace", UserRole.USER, false,
                null, null, null, 72.0, 170.0,
                ActivityLevel.MODERATELY_ACTIVE, FitnessGoal.MAINTENANCE, 8000,
                new NutritionTargets(null, null, null, null, null, null, 2500, 24.9, "NORMAL", false),
                version, Instant.EPOCH, Instant.EPOCH);
    }

    @Test
    @DisplayName("GET /me returns the profile, its completeness flag and its version as ETag")
    void getMe() throws Exception {
        given(userService.getProfile("u-first")).willReturn(profile("u-first", 3));

        mvc.perform(get("/api/users/me").with(user("u-first", "USER")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"3\""))
                .andExpect(jsonPath("$.id").value("u-first"))
                .andExpect(jsonPath("$.profileComplete").value(false))
                .andExpect(jsonPath("$.nutritionTargets.bmi").value(24.9))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    @DisplayName("PUT /me passes If-Match through and returns the new ETag")
    void conditionalUpdate() throws Exception {
        given(userService.updateProfile(eq("u-1"), any(UpdateProfileRequest.class), eq("\"3\"")))
                .willReturn(profile("u-1", 4));

        mvc.perform(put("/api/users/me").with(user("u-1", "USER"))
                        .header(HttpHeaders.IF_MATCH, "\"3\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\": 71.5}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, "\"4\""));
    }

    @Test
    @DisplayName("A stale If-Match is 412")
    void staleUpdate() throws Exception {
        given(userService.updateProfile(eq("u-1"), any(), eq("\"2\"")))
                .willThrow(new PreconditionFailedException("User u-1", 3));

        mvc.perform(put("/api/users/me").with(user("u-1", "USER"))
                        .header(HttpHeaders.IF_MATCH, "\"2\"")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\": \"Ada\"}"))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.currentVersion").value(3));
    }

    @Test
    @DisplayName("Out-of-range values and a too-young date of birth are rejected with per-field messages")
    void validation() throws Exception {
        mvc.perform(put("/api/users/me").with(user("u-1", "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weightKg": 5, "heightCm": 400, "dateOfBirth": "%s", "dailyCalorieGoal": 300}
                                """.formatted(java.time.LocalDate.now().minusYears(8))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.weightKg").value("Weight must be at least 20.0 kg"))
                .andExpect(jsonPath("$.fieldErrors.heightCm").value("Height must be at most 260.0 cm"))
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth")
                        .value("You must be at least 13 years old to use the platform"))
                .andExpect(jsonPath("$.fieldErrors.dailyCalorieGoal")
                        .value("A daily calorie goal below 800 kcal is unsafe"));

        verify(userService, never()).updateProfile(any(), any(), any());
    }

    @Test
    @DisplayName("Paging parameters are range-checked")
    void pagingBounds() throws Exception {
        mvc.perform(get("/api/users/me/measurements").param("size", "500").with(user("u-1", "USER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.size").value("size must be at most 100"));
    }

    @Test
    @DisplayName("A user may read their own profile by id")
    void readOwnProfileById() throws Exception {
        given(userService.getProfile("u-1")).willReturn(profile("u-1", 0));

        mvc.perform(get("/api/users/u-1").with(user("u-1", "USER")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A user may not read someone else's profile")
    void cannotReadOthers() throws Exception {
        mvc.perform(get("/api/users/u-2").with(user("u-1", "USER")))
                .andExpect(status().isForbidden());

        verify(userService, never()).getProfile("u-2");
    }

    @Test
    @DisplayName("A service account may read any profile")
    void serviceReadsAnyProfile() throws Exception {
        given(userService.getProfile("u-2")).willReturn(profile("u-2", 0));

        mvc.perform(get("/api/users/u-2").with(user("service-account-fitness-internal", "SERVICE")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A missing user is 404")
    void missingUser() throws Exception {
        given(userService.getProfile("ghost")).willThrow(new ResourceNotFoundException("User", "ghost"));

        mvc.perform(get("/api/users/ghost").with(user("svc", "SERVICE")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Admin endpoints are closed to regular users")
    void adminOnly() throws Exception {
        mvc.perform(get("/api/admin/users").with(user("u-1", "USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin search binds filters into the criteria record")
    void adminSearch() throws Exception {
        given(userService.search(any(), eq(0), eq(20))).willReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mvc.perform(get("/api/admin/users").param("goal", "WEIGHT_LOSS").param("q", "ada")
                        .with(user("admin-1", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        verify(userService).search(eq(new com.fitness.userservice.dto.UserSearchCriteria(
                FitnessGoal.WEIGHT_LOSS, null, "ada")), eq(0), eq(20));
    }

    @Test
    @DisplayName("No token, no profile")
    void unauthenticated() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());

        verify(userService, never()).getProfile(any());
    }
}
