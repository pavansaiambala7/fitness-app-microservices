package com.fitness.userservice.service;

import com.fitness.common.error.PreconditionFailedException;
import com.fitness.common.error.ResourceNotFoundException;
import com.fitness.userservice.audit.AuditEntryRepository;
import com.fitness.userservice.dto.MeasurementRequest;
import com.fitness.userservice.dto.UpdateProfileRequest;
import com.fitness.userservice.model.BodyMeasurement;
import com.fitness.userservice.model.User;
import com.fitness.userservice.repository.BodyMeasurementRepository;
import com.fitness.userservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Plain unit tests: Mockito supplies the repositories, no Spring context is started. Each
 * test runs in milliseconds and pins one business rule.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-15T12:00:00Z");

    @Mock
    private UserRepository users;
    @Mock
    private BodyMeasurementRepository measurements;
    @Mock
    private AuditEntryRepository auditEntries;

    private UserService service;
    private User ada;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new UserService(users, measurements, auditEntries,
                new UserMapper(new NutritionCalculator(clock)), clock);

        ada = new User("u-1", "ada@example.com", null, "Ada", "Lovelace");
        ada.updateCurrentWeight(70.0);
    }

    private static UpdateProfileRequest weightChange(double kg) {
        return new UpdateProfileRequest(null, null, null, null, kg, null, null, null, null, null);
    }

    @Test
    @DisplayName("Changing weight on the profile also records a weigh-in")
    void profileWeightChangeIsRecorded() {
        given(users.findById("u-1")).willReturn(Optional.of(ada));
        given(users.saveAndFlush(ada)).willReturn(ada);

        service.updateProfile("u-1", weightChange(68.5), null);

        ArgumentCaptor<BodyMeasurement> saved = ArgumentCaptor.forClass(BodyMeasurement.class);
        verify(measurements).save(saved.capture());
        assertThat(saved.getValue().getWeightKg()).isEqualTo(68.5);
        assertThat(saved.getValue().getMeasuredAt()).isEqualTo(NOW);
        assertThat(ada.getWeightKg()).isEqualTo(68.5);
    }

    @Test
    @DisplayName("An unchanged weight does not create a duplicate weigh-in")
    void sameWeightIsNotRecorded() {
        given(users.findById("u-1")).willReturn(Optional.of(ada));
        given(users.saveAndFlush(ada)).willReturn(ada);

        service.updateProfile("u-1", weightChange(70.0), null);

        verify(measurements, never()).save(any());
    }

    @Test
    @DisplayName("A stale If-Match aborts before anything is modified")
    void staleIfMatch() {
        // The version is assigned by Hibernate and has no setter, so a mock stands in for a
        // user loaded at version 3 - no reflection into private fields.
        User loaded = mock(User.class);
        given(loaded.getVersion()).willReturn(3L);
        given(users.findById("u-1")).willReturn(Optional.of(loaded));

        assertThatThrownBy(() -> service.updateProfile("u-1", weightChange(60.0), "\"2\""))
                .isInstanceOf(PreconditionFailedException.class);

        verify(loaded, never()).updateCurrentWeight(anyDouble());
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("A back-dated measurement is stored but does not replace the current weight")
    void backfilledMeasurementKeepsCurrentWeight() {
        BodyMeasurement latest = new BodyMeasurement(ada, 70.0, null, null, NOW.minusSeconds(3600), null);
        given(users.findById("u-1")).willReturn(Optional.of(ada));
        given(measurements.findFirstByUser_IdOrderByMeasuredAtDesc("u-1")).willReturn(Optional.of(latest));
        given(measurements.save(any(BodyMeasurement.class))).willAnswer(invocation -> invocation.getArgument(0));

        service.addMeasurement("u-1", new MeasurementRequest(75.0, null, null, NOW.minusSeconds(86_400 * 30), null));

        assertThat(ada.getWeightKg()).isEqualTo(70.0);
    }

    @Test
    @DisplayName("A newer measurement updates the current weight")
    void newerMeasurementUpdatesWeight() {
        given(users.findById("u-1")).willReturn(Optional.of(ada));
        given(measurements.findFirstByUser_IdOrderByMeasuredAtDesc("u-1")).willReturn(Optional.empty());
        given(measurements.save(any(BodyMeasurement.class))).willAnswer(invocation -> invocation.getArgument(0));

        service.addMeasurement("u-1", new MeasurementRequest(69.2, 18.0, null, null, null));

        assertThat(ada.getWeightKg()).isEqualTo(69.2);
    }

    @Test
    @DisplayName("An unknown user is a ResourceNotFoundException")
    void unknownUser() {
        given(users.findById("ghost")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProfile("ghost"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("User not found: ghost");
    }
}
