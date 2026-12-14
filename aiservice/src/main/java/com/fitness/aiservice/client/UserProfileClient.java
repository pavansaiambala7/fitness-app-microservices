package com.fitness.aiservice.client;

import com.fitness.common.http.HttpOutcome;
import com.fitness.common.http.ServiceHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * Profile lookup for personalising advice. Called from the RabbitMQ consumer, where there is
 * no end-user request and so no user token: the shared {@link ServiceHttpClient} authenticates
 * with a client-credentials service token carrying the SERVICE role.
 *
 * <p>Recommendations are useful without a profile, so every failure is "no profile".
 */
public class UserProfileClient {

    private static final Logger log = LoggerFactory.getLogger(UserProfileClient.class);

    private final ServiceHttpClient http;

    public UserProfileClient(ServiceHttpClient http) {
        this.http = http;
    }

    public Optional<UserProfile> find(String userId) {
        return switch (http.get("/api/users/{id}", UserProfile.class, userId)) {
            case HttpOutcome.Success<UserProfile>(UserProfile profile) -> Optional.ofNullable(profile);
            case HttpOutcome.NotFound<UserProfile> notFound -> Optional.empty();
            case HttpOutcome.Failure<UserProfile> failure -> {
                log.warn("Profile lookup for {} failed ({}); advice will not be personalised", userId, failure.reason());
                yield Optional.empty();
            }
        };
    }
}
