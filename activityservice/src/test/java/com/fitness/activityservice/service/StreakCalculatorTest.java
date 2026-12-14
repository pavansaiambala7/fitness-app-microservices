package com.fitness.activityservice.service;

import com.fitness.activityservice.service.StreakCalculator.Streaks;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StreakCalculatorTest {

    private final LocalDate today = LocalDate.of(2026, 3, 15);

    @Test
    @DisplayName("No training days means no streak; null is handled")
    void empty() {
        assertThat(StreakCalculator.calculate(List.of(), today)).isEqualTo(new Streaks(0, 0));
        assertThat(StreakCalculator.calculate(null, today)).isEqualTo(new Streaks(0, 0));
    }

    @Test
    @DisplayName("Consecutive days ending today count as the current streak")
    void endingToday() {
        assertThat(StreakCalculator.calculate(List.of(today, today.minusDays(1), today.minusDays(2)), today))
                .isEqualTo(new Streaks(3, 3));
    }

    @Test
    @DisplayName("A streak ending yesterday is still live - it must not reset at midnight")
    void endingYesterday() {
        assertThat(StreakCalculator.calculate(List.of(today.minusDays(1), today.minusDays(2)), today).current())
                .isEqualTo(2);
    }

    @Test
    @DisplayName("A gap of two or more days breaks the current streak but not the longest")
    void gapBreaksCurrent() {
        Streaks streaks = StreakCalculator.calculate(
                List.of(today.minusDays(3), today.minusDays(4), today.minusDays(5)), today);
        assertThat(streaks).isEqualTo(new Streaks(0, 3));
    }

    @Test
    @DisplayName("Several sessions on one day count once; input order does not matter")
    void duplicatesAndOrder() {
        assertThat(StreakCalculator.calculate(List.of(today, today, today, today.minusDays(1)), today).current())
                .isEqualTo(2);
        assertThat(StreakCalculator.calculate(List.of(today.minusDays(2), today, today.minusDays(1)), today).current())
                .isEqualTo(3);
    }

    @Test
    @DisplayName("The longest streak is found even when it is not the current one")
    void longestInThePast() {
        Streaks streaks = StreakCalculator.calculate(List.of(today,
                today.minusDays(5), today.minusDays(6), today.minusDays(7), today.minusDays(8)), today);
        assertThat(streaks).isEqualTo(new Streaks(1, 4));
    }
}
