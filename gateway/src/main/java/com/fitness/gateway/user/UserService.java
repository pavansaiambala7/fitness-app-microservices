package com.fitness.gateway.user;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;

@Service
@Slf4j
@RequiredArgsConstructor
public class UserService {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final WebClient userServiceWebClient;

    /**
     * Whether the subject already has an account.
     *
     * <p>A 404 means "not provisioned yet", which is the normal first-login case,
     * so it resolves to {@code false} rather than raising. Only genuine failures
     * (timeouts, 5xx) propagate, and the caller treats those as non-fatal.
     */
    public Mono<Boolean> validateUser(String keycloakId) {
        return userServiceWebClient.get()
                .uri("/api/users/{userId}/validate", keycloakId)
                .retrieve()
                .bodyToMono(Boolean.class)
                .timeout(TIMEOUT)
                .onErrorResume(WebClientResponseException.NotFound.class, e -> Mono.just(false))
                .defaultIfEmpty(false);
    }

    public Mono<UserResponse> registerUser(RegisterRequest request) {
        log.info("Provisioning user for Keycloak subject {}", request.getKeycloakId());
        return userServiceWebClient.post()
                .uri("/api/users/register")
                .bodyValue(request)
                .retrieve()
                .bodyToMono(UserResponse.class)
                .timeout(TIMEOUT)
                // One retry with backoff covers a rolling restart of the user service.
                // 4xx responses are not retried - they will fail identically.
                .retryWhen(Retry.backoff(1, Duration.ofMillis(300))
                        .filter(this::isRetryable))
                .onErrorResume(WebClientResponseException.class, e -> {
                    if (e.getStatusCode() == HttpStatus.CONFLICT) {
                        // Another request for the same user won the race. Not an error.
                        return Mono.empty();
                    }
                    log.warn("User provisioning failed with {}: {}", e.getStatusCode(), e.getMessage());
                    return Mono.empty();
                });
    }

    private boolean isRetryable(Throwable error) {
        if (error instanceof WebClientResponseException wcre) {
            return wcre.getStatusCode().is5xxServerError();
        }
        return true;
    }
}
