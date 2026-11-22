package com.fitness.aiservice.client;

import com.fitness.aiservice.dto.UserProfileDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Optional;

/**
 * Fetches the profile used to personalise coaching. Recommendations are useful
 * without it and must not fail because of it, so every error path returns empty
 * and the caller falls back to population-level advice.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class UserServiceClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final WebClient userServiceWebClient;

    public Optional<UserProfileDTO> fetchProfile(String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(userServiceWebClient.get()
                    .uri("/api/users/{userId}", userId)
                    .retrieve()
                    .bodyToMono(UserProfileDTO.class)
                    .timeout(TIMEOUT)
                    .onErrorResume(e -> {
                        log.debug("Profile lookup failed for {}: {}", userId, e.getMessage());
                        return Mono.empty();
                    })
                    .block());
        } catch (Exception e) {
            log.debug("Profile lookup failed for {}: {}", userId, e.getMessage());
            return Optional.empty();
        }
    }
}
