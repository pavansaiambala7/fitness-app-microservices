package com.fitness.aiservice;

import com.fitness.aiservice.client.UserProfile;
import com.fitness.aiservice.client.UserProfileClient;
import com.fitness.aiservice.messaging.ActivityMessageListener;
import com.fitness.aiservice.recommendation.PendingRecommendations;
import com.fitness.aiservice.recommendation.RecommendationRepository;
import com.fitness.aiservice.recommendation.RecommendationResponse;
import com.fitness.aiservice.recommendation.RecommendationService;
import com.fitness.aiservice.recommendation.model.GeneratedBy;
import com.fitness.common.messaging.ActivityLoggedMessage;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.request.async.DeferredResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * The AI service end to end against PostgreSQL (the pgvector image, as in docker-compose):
 * Flyway, Hibernate validation, the embeddable-record element collection, real commits and the
 * after-commit long-poll completion. No Gemini key is configured, so the retrieval fallback runs
 * - which is also what proves that no network call is attempted without one.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
@MockitoBean(types = UserProfileClient.class)
class AiIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    private final ActivityMessageListener listener;
    private final RecommendationService recommendations;
    private final RecommendationRepository repository;
    private final PendingRecommendations pending;
    private final UserProfileClient profiles;
    private final EntityManagerFactory entityManagerFactory;

    AiIntegrationTest(ActivityMessageListener listener, RecommendationService recommendations,
                      RecommendationRepository repository, PendingRecommendations pending,
                      UserProfileClient profiles, EntityManagerFactory entityManagerFactory) {
        this.listener = listener;
        this.recommendations = recommendations;
        this.repository = repository;
        this.pending = pending;
        this.profiles = profiles;
        this.entityManagerFactory = entityManagerFactory;
    }

    private static ActivityLoggedMessage activity(String userId) {
        return new ActivityLoggedMessage(UUID.randomUUID().toString(), userId, "RUNNING", 45, 520, true, "MET",
                "HIGH", 150, 8.0, null, null, LocalDateTime.now().minusHours(1), Map.of());
    }

    @Test
    @DisplayName("A message produces one stored, grounded fallback recommendation; redelivery is a no-op")
    void storesAndIsIdempotent() {
        given(profiles.find(anyString())).willReturn(Optional.of(
                new UserProfile(30, "MALE", 80.0, 180.0, "MODERATELY_ACTIVE", "MAINTENANCE", null)));
        ActivityLoggedMessage message = activity("user-" + UUID.randomUUID());

        listener.onActivityLogged(message, "req-12345678");
        listener.onActivityLogged(message, "req-12345678"); // at-least-once delivery

        assertThat(repository.count()).isPositive();
        RecommendationResponse stored = recommendations.forActivity(message.userId(), message.activityId()).orElseThrow();
        assertThat(stored.generatedBy()).isEqualTo(GeneratedBy.RETRIEVAL_FALLBACK);
        assertThat(stored.ragGrounded()).isTrue();
        assertThat(stored.dietGuidance()).contains("for your 80 kg").contains("24 g"); // 0.3 g/kg
        assertThat(stored.improvements()).hasSize(3);
        assertThat(stored.nutritionTips()).hasSize(4).first().asString().startsWith("Spread protein");
        assertThat(recommendations.forUser(message.userId(), 0, 10)).hasSize(1);
    }

    @Test
    @DisplayName("A malformed message is rejected straight to the dead-letter queue")
    void malformedMessage() {
        ActivityLoggedMessage noId = new ActivityLoggedMessage(null, "u", "RUNNING", 30, 300, true, "MET", "LOW",
                null, null, null, null, LocalDateTime.now(), Map.of());

        assertThatThrownBy(() -> listener.onActivityLogged(noId, null))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }

    @Test
    @DisplayName("A client waiting on the long poll is completed once the recommendation commits")
    void longPollCompletesAfterCommit() {
        given(profiles.find(anyString())).willReturn(Optional.empty());
        ActivityLoggedMessage message = activity("user-" + UUID.randomUUID());
        DeferredResult<ResponseEntity<?>> waiting = new DeferredResult<>(30_000L);
        pending.register(message.userId(), message.activityId(), waiting);

        listener.onActivityLogged(message, null);

        assertThat(waiting.hasResult()).isTrue();
        assertThat(waiting.getResult()).isInstanceOfSatisfying(ResponseEntity.class,
                response -> assertThat(response.getStatusCode().value()).isEqualTo(200));
    }

    @Test
    @DisplayName("Listing recommendations loads every item list with one batched query (@BatchSize)")
    void batchFetchAvoidsNPlusOne() {
        given(profiles.find(anyString())).willReturn(Optional.empty());
        String userId = "user-" + UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            listener.onActivityLogged(activity(userId), null);
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        List<RecommendationResponse> page = recommendations.forUser(userId, 0, 10);

        assertThat(page).hasSize(5).allSatisfy(r -> assertThat(r.safety()).hasSize(3));
        // the page query + its count query + one IN (...) query for all items
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
    }
}
