package com.fitness.activityservice.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The streak used to be {@code Math.min(totalWorkouts, 7)}, which reported a
 * seven-day streak after seven sessions even if they all happened on one day.
 * These cases pin the real behaviour.
 */
class StreakCalculationTest {

    private final LocalDate today = LocalDate.of(2026, 3, 15);

    /** The method under test needs no collaborators, so a bare instance is enough. */
    private final ActivityService service = new ActivityService(null, null, null, null);

    @Test
    @DisplayName("No training days means no streak")
    void emptyHistory() {
        ActivityService.StreakResult result = service.calculateStreaks(Collections.emptyList(), today);

        assertThat(result.current()).isZero();
        assertThat(result.longest()).isZero();
    }

    @Test
    @DisplayName("Null history is handled rather than throwing")
    void nullHistory() {
        assertThat(service.calculateStreaks(null, today).current()).isZero();
    }

    @Test
    @DisplayName("Consecutive days ending today count as the current streak")
    void consecutiveDaysEndingToday() {
        List<LocalDate> days = List.of(today, today.minusDays(1), today.minusDays(2));

        ActivityService.StreakResult result = service.calculateStreaks(days, today);

        assertThat(result.current()).isEqualTo(3);
        assertThat(result.longest()).isEqualTo(3);
    }

    @Test
    @DisplayName("A streak ending yesterday is still live - it should not reset at midnight")
    void streakEndingYesterdayIsStillCurrent() {
        List<LocalDate> days = List.of(today.minusDays(1), today.minusDays(2));

        assertThat(service.calculateStreaks(days, today).current()).isEqualTo(2);
    }

    @Test
    @DisplayName("A gap of two or more days breaks the current streak")
    void gapBreaksCurrentStreak() {
        List<LocalDate> days = List.of(today.minusDays(3), today.minusDays(4), today.minusDays(5));

        ActivityService.StreakResult result = service.calculateStreaks(days, today);

        assertThat(result.current()).isZero();
        // The historical run is still reported.
        assertThat(result.longest()).isEqualTo(3);
    }

    @Test
    @DisplayName("Several sessions on the same day count as one day, not several")
    void duplicateDaysCountOnce() {
        // The repository query returns distinct dates, but a caller passing duplicates
        // must not inflate the streak.
        List<LocalDate> days = List.of(today, today, today, today.minusDays(1));

        assertThat(service.calculateStreaks(days, today).current()).isEqualTo(2);
    }

    @Test
    @DisplayName("Input order does not matter")
    void unorderedInput() {
        List<LocalDate> days = List.of(today.minusDays(2), today, today.minusDays(1));

        assertThat(service.calculateStreaks(days, today).current()).isEqualTo(3);
    }

    @Test
    @DisplayName("The longest streak is found even when it is not the current one")
    void longestStreakFromHistory() {
        List<LocalDate> days = List.of(
                today,                    // current run of 1
                today.minusDays(5),       // historical run of 4
                today.minusDays(6),
                today.minusDays(7),
                today.minusDays(8));

        ActivityService.StreakResult result = service.calculateStreaks(days, today);

        assertThat(result.current()).isEqualTo(1);
        assertThat(result.longest()).isEqualTo(4);
    }

    @Test
    @DisplayName("A single session today is a one-day streak")
    void singleDayToday() {
        ActivityService.StreakResult result = service.calculateStreaks(List.of(today), today);

        assertThat(result.current()).isEqualTo(1);
        assertThat(result.longest()).isEqualTo(1);
    }

    @Test
    @DisplayName("A streak spanning a month boundary is continuous")
    void spansMonthBoundary() {
        LocalDate march1 = LocalDate.of(2026, 3, 1);
        List<LocalDate> days = List.of(march1, march1.minusDays(1), march1.minusDays(2));

        assertThat(service.calculateStreaks(days, march1).current()).isEqualTo(3);
    }
}
