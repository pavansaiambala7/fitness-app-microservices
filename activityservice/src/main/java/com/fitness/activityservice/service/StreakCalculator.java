package com.fitness.activityservice.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.NavigableSet;
import java.util.TreeSet;

/**
 * Training streaks from the set of days a user trained. Pure and static: no Spring, no state.
 *
 * <p>The input goes into a {@link TreeSet}, which removes duplicate days (several sessions
 * on one day count once) and keeps them sorted whatever order the database returned - the
 * JPQL ordering of a cast date is dialect-dependent, so it is not relied on.
 */
public final class StreakCalculator {

    private StreakCalculator() {
    }

    public record Streaks(int current, int longest) {
        static final Streaks NONE = new Streaks(0, 0);
    }

    /**
     * The current streak may end today <em>or yesterday</em>: otherwise everyone's streak
     * would read zero each morning until they trained again.
     */
    public static Streaks calculate(Collection<LocalDate> trainingDays, LocalDate today) {
        if (trainingDays == null || trainingDays.isEmpty()) {
            return Streaks.NONE;
        }
        NavigableSet<LocalDate> days = new TreeSet<>(trainingDays);
        List<LocalDate> newestFirst = List.copyOf(days.descendingSet());

        int current = 0;
        LocalDate latest = newestFirst.get(0);
        if (latest.equals(today) || latest.equals(today.minusDays(1))) {
            current = 1;
            while (current < newestFirst.size()
                    && newestFirst.get(current).equals(latest.minusDays(current))) {
                current++;
            }
        }

        int longest = 1;
        int run = 1;
        LocalDate previous = null;
        for (LocalDate day : days) { // ascending
            run = previous != null && day.equals(previous.plusDays(1)) ? run + 1 : 1;
            longest = Math.max(longest, run);
            previous = day;
        }
        return new Streaks(current, Math.max(longest, current));
    }
}
