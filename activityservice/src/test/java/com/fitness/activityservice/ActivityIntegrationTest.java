package com.fitness.activityservice;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.client.UserProfileClient;
import com.fitness.activityservice.csv.ActivityCsvService;
import com.fitness.activityservice.dto.ActivityFilter;
import com.fitness.activityservice.dto.ActivityRequest;
import com.fitness.activityservice.dto.ExerciseSetRequest;
import com.fitness.activityservice.dto.Responses.ActivityResponse;
import com.fitness.activityservice.dto.Responses.ActivityStats;
import com.fitness.activityservice.dto.Responses.ImportReport;
import com.fitness.activityservice.model.ActivityType;
import com.fitness.activityservice.model.CalorieMethod;
import com.fitness.activityservice.repository.ActivityRepository;
import com.fitness.activityservice.service.ActivityQueryService;
import com.fitness.activityservice.service.ActivityService;
import com.fitness.activityservice.service.ActivityStatsService;
import com.fitness.common.error.BusinessRuleException;
import com.fitness.common.error.DuplicateResourceException;
import com.fitness.common.messaging.ActivityLoggedMessage;
import com.fitness.common.web.PageResponse;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import com.fitness.activityservice.outbox.OutboxEvent;
import com.fitness.activityservice.outbox.OutboxRelay;
import com.fitness.activityservice.outbox.OutboxRepository;
import org.mockito.ArgumentMatchers;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * The whole service against a real MySQL 8: Flyway migrations, Hibernate validation of the
 * schema, real transactions and commits. RabbitMQ and the user service are mocked at their
 * client beans - what is under test is when and what this service sends, not the broker.
 *
 * <p>No test-managed transaction wraps these tests (this is not {@code @DataJpaTest}), so
 * commits are real - which is exactly what the after-commit tests need. Each test uses its
 * own user id, so tests do not see each other's rows.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
@MockitoBean(types = {RabbitTemplate.class, UserProfileClient.class})
class ActivityIntegrationTest {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

    private final RabbitTemplate rabbitTemplate;
    private final UserProfileClient profiles;
    private final ActivityService commands;
    private final ActivityQueryService queries;
    private final ActivityStatsService stats;
    private final ActivityCsvService csv;
    private final ActivityRepository repository;
    private final TransactionTemplate transaction;
    private final EntityManagerFactory entityManagerFactory;
    private final OutboxRepository outbox;
    private final OutboxRelay relay;

    /** Stands in for the channel RabbitTemplate.invoke(...) hands to the relay. */
    private final RabbitOperations broker = mock(RabbitOperations.class);
    /** activityId -> how many times it was published. */
    private final Map<String, AtomicInteger> publishedCount = new ConcurrentHashMap<>();

    ActivityIntegrationTest(RabbitTemplate rabbitTemplate, UserProfileClient profiles, ActivityService commands,
                            ActivityQueryService queries, ActivityStatsService stats, ActivityCsvService csv,
                            ActivityRepository repository, TransactionTemplate transaction,
                            EntityManagerFactory entityManagerFactory, OutboxRepository outbox, OutboxRelay relay) {
        this.outbox = outbox;
        this.relay = relay;
        this.rabbitTemplate = rabbitTemplate;
        this.profiles = profiles;
        this.commands = commands;
        this.queries = queries;
        this.stats = stats;
        this.csv = csv;
        this.repository = repository;
        this.transaction = transaction;
        this.entityManagerFactory = entityManagerFactory;
    }

    /**
     * A 30-minute run without heart rate is HIGH intensity (MET >= 8 for >= 20 minutes), so
     * the MET is scaled by 1.3: 9.8 x 1.3 x 3.5 x 80 kg / 200 x 30 min = 535 kcal.
     */
    private static final int RUN_KCAL = 535;

    private String userId;

    @BeforeEach
    void setUp() {
        userId = "user-" + UUID.randomUUID();
        UserProfile profile = new UserProfile(userId, 80.0, 30, "MALE", new UserProfile.NutritionTargets(2500));
        given(profiles.findOrUnknown(anyString())).willReturn(profile);
        given(profiles.findAsync(anyString())).willReturn(CompletableFuture.completedFuture(Optional.of(profile)));

        // invoke(callback) runs the callback against our mock channel, as the real template would.
        given(rabbitTemplate.invoke(ArgumentMatchers.<RabbitOperations.OperationsCallback<Object>>any()))
                .willAnswer(invocation -> invocation.<RabbitOperations.OperationsCallback<Object>>getArgument(0)
                        .doInRabbit(broker));
        org.mockito.Mockito.doAnswer(invocation -> {
            ActivityLoggedMessage message = invocation.getArgument(2);
            publishedCount.computeIfAbsent(message.activityId(), id -> new AtomicInteger()).incrementAndGet();
            return null;
        }).when(broker).convertAndSend(anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class));
    }

    private static ActivityRequest run(LocalDateTime start, int minutes) {
        return new ActivityRequest(ActivityType.RUNNING, minutes, null, 3000, null, 5.0, start, Map.of(), null);
    }

    @Test
    @DisplayName("Tracking writes an outbox row in the same transaction; the relay publishes it with a confirm")
    void outboxRelayPublishes() {
        ActivityResponse saved = commands.track(userId, run(LocalDateTime.now().minusHours(1), 30));

        assertThat(outbox.findByAggregateId(saved.id())).singleElement()
                .satisfies(event -> assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.PENDING));

        relay.relayPending();

        assertThat(publishedCount.get(saved.id())).hasValue(1);
        verify(broker, org.mockito.Mockito.atLeastOnce()).waitForConfirmsOrDie(org.mockito.ArgumentMatchers.anyLong());
        assertThat(outbox.findByAggregateId(saved.id())).singleElement()
                .satisfies(event -> assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.SENT));
    }

    @Test
    @DisplayName("A rolled-back activity leaves no outbox row, so nothing can ever be published for it")
    void rollbackLeavesNoOutboxRow() {
        long before = outbox.count();
        transaction.executeWithoutResult(status -> {
            commands.track(userId, run(LocalDateTime.now().minusHours(2), 30)); // joins this transaction
            status.setRollbackOnly();
        });

        assertThat(outbox.count()).isEqualTo(before);
        assertThat(repository.findAll()).noneMatch(activity -> activity.getUserId().equals(userId));
    }

    @Test
    @DisplayName("An unconfirmed publish stays PENDING and is retried later, with backoff")
    void failedPublishIsRetried() {
        relay.relayPending(); // drain rows other tests left behind
        ActivityResponse saved = commands.track(userId, run(LocalDateTime.now().minusHours(4), 30));
        org.mockito.Mockito.doThrow(new org.springframework.amqp.AmqpTimeoutException("no confirm"))
                .when(broker).waitForConfirmsOrDie(org.mockito.ArgumentMatchers.anyLong());

        relay.relayPending();

        OutboxEvent event = outbox.findByAggregateId(saved.id()).get(0);
        assertThat(event.getStatus()).isEqualTo(OutboxEvent.Status.PENDING);
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isAfter(java.time.Instant.now());
        assertThat(event.getLastError()).contains("no confirm");

        org.mockito.Mockito.reset(broker);
        assertThat(relay.relayPending()).as("not due yet").isZero();
    }

    @Test
    @DisplayName("Four relays running at once publish every event exactly once (FOR UPDATE SKIP LOCKED)")
    void concurrentRelaysDoNotDoublePublish() throws Exception {
        relay.relayPending();
        List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            ids.add(commands.track(userId, run(LocalDateTime.now().minusMinutes(30L + i * 70L), 30)).id());
        }

        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> runs = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            runs.add(pool.submit(() -> {
                go.await();
                return relay.relayPending();
            }));
        }
        go.countDown();
        int total = 0;
        for (Future<Integer> run : runs) {
            total += run.get(1, TimeUnit.MINUTES);
        }
        pool.shutdown();

        assertThat(total).isEqualTo(20);
        assertThat(ids).allSatisfy(id -> assertThat(publishedCount.get(id)).hasValue(1));
    }

    @Test
    @DisplayName("The same session twice is a duplicate")
    void duplicate() {
        LocalDateTime start = LocalDateTime.now().minusHours(3).withNano(0);
        commands.track(userId, run(start, 30));

        assertThatThrownBy(() -> commands.track(userId, run(start, 30)))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    @DisplayName("Sets are stored with their exercises; unknown exercise ids are a 422")
    void exerciseSets() {
        ActivityRequest workout = new ActivityRequest(ActivityType.WEIGHT_TRAINING, 50, null, null, null, null,
                LocalDateTime.now().minusHours(1), null, List.of(
                new ExerciseSetRequest(1L, 1, 5, 100.0, 8.0),
                new ExerciseSetRequest(1L, 2, 5, 100.0, 8.5)));

        ActivityResponse saved = commands.track(userId, workout);

        assertThat(queries.get(userId, saved.id()).sets()).hasSize(2)
                .allSatisfy(set -> assertThat(set.exerciseName()).isEqualTo("Back Squat"));
        assertThat(saved.volumeLoadKg()).isEqualTo(1000.0);

        ActivityRequest unknown = new ActivityRequest(ActivityType.WEIGHT_TRAINING, 50, null, null, null, null,
                LocalDateTime.now().minusHours(5), null, List.of(new ExerciseSetRequest(9999L, 1, 5, 50.0, null)));
        assertThatThrownBy(() -> commands.track(userId, unknown))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("9999");
    }

    @Test
    @DisplayName("Listing a page of sessions with sets takes a fixed number of statements, not N+1")
    void listingAvoidsNPlusOne() {
        for (int i = 0; i < 6; i++) {
            commands.track(userId, new ActivityRequest(ActivityType.WEIGHT_TRAINING, 40, null, null, null, null,
                    LocalDateTime.now().minusDays(i + 1), null,
                    List.of(new ExerciseSetRequest(5L, 1, 8, 60.0, null), new ExerciseSetRequest(9L, 2, 10, null, null))));
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        PageResponse<ActivityResponse> page = queries.list(userId, ActivityFilter.NONE, 0, 20);

        assertThat(page.content()).hasSize(6).allSatisfy(activity -> assertThat(activity.sets()).hasSize(2));
        // page query + count query + one fetch-join for all sets and exercises
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
    }

    @Test
    @DisplayName("Stats aggregate correctly from the parallel queries")
    void liveStats() {
        // The service's clock is UTC; "today" must be the same day it uses.
        LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
        commands.track(userId, run(today.atTime(0, 30), 30));
        commands.track(userId, run(today.minusDays(1).atTime(7, 0), 30));
        commands.track(userId, run(today.minusDays(10).atTime(7, 0), 30));

        ActivityStats result = stats.liveStats(userId);

        assertThat(result.totalWorkouts()).isEqualTo(3);
        assertThat(result.totalCaloriesBurned()).isEqualTo(3 * RUN_KCAL);
        assertThat(result.caloriesBurnedToday()).isEqualTo(RUN_KCAL);
        assertThat(result.caloriesBurnedThisWeek()).isEqualTo(2 * RUN_KCAL);
        assertThat(result.stepsToday()).isEqualTo(3000);
        assertThat(result.activeStreakDays()).isEqualTo(2);
        assertThat(result.dailyCalorieGoal()).isEqualTo(2500);
        assertThat(result.caloriesByDayLast7Days()).hasSize(7).containsEntry(today.toString(), (long) RUN_KCAL);
        assertThat(result.breakdownByType()).singleElement()
                .satisfies(row -> assertThat(row.sessions()).isEqualTo(3));
    }

    @Test
    @DisplayName("CSV import validates per row, skips duplicates, and export streams it back")
    void csvRoundTrip() throws Exception {
        String file = """
                type,startTime,durationMinutes,averageHeartRate,caloriesBurned
                running,2026-01-05T07:00:00,30,150,
                CYCLING,2026-01-06T07:00:00,60,,500
                RUNNING,2026-01-05T07:00:00,30,150,
                yoga,2026-01-07T07:00:00,0,,
                swimming,not-a-date,40,,
                """;

        ImportReport report = csv.importCsv(userId, new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8)));

        assertThat(report.imported()).isEqualTo(2);
        assertThat(report.skippedDuplicates()).isEqualTo(1);
        assertThat(report.rejected()).extracting(ImportReport.RowError::line).containsExactly(5, 6);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        csv.export(userId, out);
        List<String> lines = out.toString(StandardCharsets.UTF_8).lines().toList();
        assertThat(lines).hasSize(3);
        assertThat(lines.get(1)).contains("CYCLING", "500", "REPORTED");
        assertThat(lines.get(2)).contains("RUNNING", "HEART_RATE");
    }

    @Test
    @DisplayName("A calorie estimate from heart rate is labelled as such")
    void heartRateMethod() {
        ActivityResponse saved = commands.track(userId, new ActivityRequest(ActivityType.RUNNING, 30, null, null, 150,
                null, LocalDateTime.now().minusMinutes(40), null, null));

        assertThat(saved.calorieMethod()).isEqualTo(CalorieMethod.HEART_RATE);
        assertThat(saved.caloriesBurned()).isEqualTo(441);
    }
}
