package com.fitness.userservice.repository;

import com.fitness.userservice.config.AppConfig;
import com.fitness.userservice.dto.UserSearchCriteria;
import com.fitness.userservice.model.BodyMeasurement;
import com.fitness.userservice.model.FitnessGoal;
import com.fitness.userservice.model.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Persistence tests against a real PostgreSQL in a throwaway Docker container.
 *
 * <p>An in-memory H2 would be faster but would test the wrong thing: Flyway's SQL is
 * Postgres SQL, and constraint behaviour, sequences and {@code TIMESTAMP WITH TIME ZONE}
 * differ between databases. Starting the context at all proves the migrations apply and that
 * Hibernate's {@code ddl-auto=validate} accepts the entities against them.
 *
 * <p>{@code disabledWithoutDocker} skips (rather than fails) the class on a machine without
 * Docker; CI always has it.
 *
 * <p>{@code @DataJpaTest} wraps each test in a transaction that is rolled back afterwards.
 * Tests that need real commits - optimistic locking needs two - opt out with
 * {@code NOT_SUPPORTED} and manage transactions themselves.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@Import(AppConfig.class)
class UserPersistenceTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private final UserRepository users;
    private final BodyMeasurementRepository measurements;
    private final EntityManager entityManager;
    private final EntityManagerFactory entityManagerFactory;
    private final PlatformTransactionManager transactionManager;

    private Statistics statistics;

    UserPersistenceTest(UserRepository users, BodyMeasurementRepository measurements, EntityManager entityManager,
                        EntityManagerFactory entityManagerFactory, PlatformTransactionManager transactionManager) {
        this.users = users;
        this.measurements = measurements;
        this.entityManager = entityManager;
        this.entityManagerFactory = entityManagerFactory;
        this.transactionManager = transactionManager;
    }

    @BeforeEach
    void resetStatistics() {
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
    }

    private User persistUserWithMeasurements(String id, FitnessGoal goal, int measurementCount) {
        User user = new User(id, id + "@example.com", null, "Name-" + id, "Surname");
        user.setFitnessGoal(goal);
        users.save(user);
        for (int i = 0; i < measurementCount; i++) {
            measurements.save(new BodyMeasurement(user, 70.0 + i, null, null,
                    Instant.parse("2026-01-01T00:00:00Z").plusSeconds(86_400L * i), null));
        }
        return user;
    }

    @Test
    @DisplayName("Auditing fills timestamps and a new entity starts at version 0")
    void auditingAndVersion() {
        User saved = users.saveAndFlush(new User("u-audit", "a@b.c", null, "A", "B"));

        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getVersion()).isZero();
    }

    @Test
    @DisplayName("The entity graph loads a user and their measurements in a single statement")
    void entityGraphAvoidsSecondQuery() {
        persistUserWithMeasurements("u-graph", FitnessGoal.MAINTENANCE, 3);
        entityManager.flush();
        entityManager.clear(); // drop the first-level cache so the next read really hits the DB
        statistics.clear();

        User loaded = users.findWithMeasurementsById("u-graph").orElseThrow();
        assertThat(loaded.getMeasurements()).hasSize(3);

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Without the graph, touching the lazy collection costs a second query")
    void lazyCollectionCostsAQuery() {
        persistUserWithMeasurements("u-lazy", FitnessGoal.MAINTENANCE, 3);
        entityManager.flush();
        entityManager.clear();
        statistics.clear();

        User loaded = users.findById("u-lazy").orElseThrow();
        assertThat(loaded.getMeasurements()).hasSize(3);

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Measurements come back newest first, thanks to @OrderBy")
    void measurementsAreOrdered() {
        persistUserWithMeasurements("u-order", FitnessGoal.MAINTENANCE, 3);
        entityManager.flush();
        entityManager.clear();

        List<BodyMeasurement> history = users.findWithMeasurementsById("u-order").orElseThrow().getMeasurements();

        assertThat(history).extracting(BodyMeasurement::getWeightKg).containsExactly(72.0, 71.0, 70.0);
    }

    @Test
    @DisplayName("Specifications combine only the filters that were supplied")
    void specificationSearch() {
        persistUserWithMeasurements("u-loss-1", FitnessGoal.WEIGHT_LOSS, 0);
        persistUserWithMeasurements("u-loss-2", FitnessGoal.WEIGHT_LOSS, 0);
        persistUserWithMeasurements("u-gain", FitnessGoal.MUSCLE_GAIN, 0);
        entityManager.flush();

        assertThat(users.findAll(UserSpecifications.matching(
                new UserSearchCriteria(FitnessGoal.WEIGHT_LOSS, null, null)), PageRequest.of(0, 10)))
                .extracting(User::getId).containsExactlyInAnyOrder("u-loss-1", "u-loss-2");

        assertThat(users.findAll(UserSpecifications.matching(
                new UserSearchCriteria(null, null, "U-GAIN")), PageRequest.of(0, 10)))
                .extracting(User::getId).containsExactly("u-gain");
    }

    @Test
    @DisplayName("LIKE wildcards in the search text are matched literally")
    void likeWildcardsAreEscaped() {
        persistUserWithMeasurements("u-plain", FitnessGoal.MAINTENANCE, 0);
        entityManager.flush();

        assertThat(users.findAll(UserSpecifications.matching(new UserSearchCriteria(null, null, "%")),
                PageRequest.of(0, 10))).isEmpty();
    }

    @Test
    @DisplayName("Measurement counts for a page of users come from one grouped query")
    void batchedCounts() {
        persistUserWithMeasurements("u-c1", FitnessGoal.MAINTENANCE, 2);
        persistUserWithMeasurements("u-c2", FitnessGoal.MAINTENANCE, 5);
        entityManager.flush();
        statistics.clear();

        List<UserMeasurementCount> counts = measurements.countByUserIds(List.of("u-c1", "u-c2"));

        assertThat(counts).containsExactlyInAnyOrder(new UserMeasurementCount("u-c1", 2),
                new UserMeasurementCount("u-c2", 5));
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("The database rejects an impossible weight even if validation is bypassed")
    void checkConstraint() {
        User user = users.save(new User("u-check", "c@d.e", null, "C", "D"));
        measurements.save(new BodyMeasurement(user, 5.0, null, null, Instant.now(), null));

        // Flushing through the raw EntityManager bypasses Spring's exception translation, so
        // this is JPA's PersistenceException; the root cause is the driver's SQLException.
        assertThatThrownBy(() -> entityManager.flush())
                .isInstanceOf(jakarta.persistence.PersistenceException.class)
                .rootCause()
                .hasMessageContaining("ck_measurement_weight");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Two transactions editing the same row: the second to commit loses")
    void optimisticLocking() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> users.save(new User("u-race", "r@s.t", null, "R", "S")));

        // Both "requests" load version 0.
        User first = tx.execute(status -> users.findById("u-race").orElseThrow());
        User second = tx.execute(status -> users.findById("u-race").orElseThrow());

        first.setFirstName("First");
        tx.executeWithoutResult(status -> users.save(first)); // version 0 -> 1

        second.setFirstName("Second");
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> users.save(second)))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        String persistedName = tx.execute(status -> users.findById("u-race").orElseThrow().getFirstName());
        assertThat(persistedName).isEqualTo("First");
        tx.executeWithoutResult(status -> users.deleteById("u-race"));
    }
}
