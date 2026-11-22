package com.fitness.activityservice.client;

import com.fitness.activityservice.dto.UserProfileDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Optional;

/**
 * Read-only view onto the user service.
 *
 * <p>Every method here degrades rather than throws: an activity log must not fail
 * because the profile lookup was slow or the user service was redeploying. The
 * caller substitutes defaults when an empty Optional comes back.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class UserServiceClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final WebClient userServiceWebClient;

    public boolean userExists(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(userServiceWebClient.get()
                    .uri("/api/users/{userId}/validate", userId)
                    .retrieve()
                    .bodyToMono(Boolean.class)
                    .timeout(TIMEOUT)
                    .onErrorResume(WebClientResponseException.NotFound.class, e -> Mono.just(false))
                    .block());
        } catch (Exception e) {
            log.warn("User validation call failed for {}, treating as unverified: {}", userId, e.getMessage());
            return false;
        }
    }

    public Optional<UserProfileDTO> fetchProfile(String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(userServiceWebClient.get()
                    .uri("/api/users/{userId}", userId)
                    .retrieve()
                    .onStatus(status -> status == HttpStatus.NOT_FOUND,
                            response -> Mono.empty())
                    .bodyToMono(UserProfileDTO.class)
                    .timeout(TIMEOUT)
                    .onErrorResume(e -> {
                        log.warn("Profile lookup failed for {}, falling back to defaults: {}", userId, e.getMessage());
                        return Mono.empty();
                    })
                    .block());
        } catch (Exception e) {
            log.warn("Profile lookup failed for {}: {}", userId, e.getMessage());
            return Optional.empty();
        }
    }
}
