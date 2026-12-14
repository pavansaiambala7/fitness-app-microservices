package com.fitness.activityservice.service;

import com.fitness.activityservice.client.UserProfile;
import com.fitness.activityservice.client.UserProfileClient;
import com.fitness.activityservice.dto.Responses.ActivityStats;
import com.fitness.activityservice.dto.Responses.TypeBreakdown;
import com.fitness.activityservice.repository.ActivityRepository;
import com.fitness.activityservice.repository.DailyCalories;
import com.fitness.activityservice.repository.StatsTotals;
import com.fitness.activityservice.repository.TypeBreakdownRow;
import com.fitness.common.logging.LogExecutionTime;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Dashboard statistics, computed from independent queries run in parallel.
 *
 * <h2>Before</h2>
 * Nine queries one after another, then a blocking HTTP call for the calorie goal - all inside
 * one transaction holding one connection. Latency was the <em>sum</em> of all ten.
 *
 * <h2>After</h2>
 * Six aggregate queries collapsed into one ({@code SUM(CASE WHEN ...)}), leaving four
 * independent queries plus the profile lookup. They start together; latency is the
 * <em>slowest</em> of them. Each query runs on a pool thread in its own read-only
 * transaction (declared on the repository) with its own connection - a JPA
 * {@code EntityManager} is not thread-safe, so a single transaction could not be shared
 * across threads anyway. The pool is bounded and the connection pool is larger than the
 * fan-out of one request.
 *
 * <p>{@code allOf(...).orTimeout(...)} bounds the whole thing: a hung query yields a 504
 * rather than a hung request thread.
 */
@Service
@LogExecutionTime
public class ActivityStatsService {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final ActivityRepository activities;
    private final UserProfileClient profiles;
    private final Executor executor;
    private final Clock clock;

    public ActivityStatsService(ActivityRepository activities, UserProfileClient profiles,
                                @Qualifier("statsExecutor") Executor executor, Clock clock) {
        this.activities = activities;
        this.profiles = profiles;
        this.executor = executor;
        this.clock = clock;
    }

    public ActivityStats liveStats(String userId) {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime weekStart = today.minusDays(6).atStartOfDay();
        LocalDateTime tomorrowStart = today.plusDays(1).atStartOfDay();

        CompletableFuture<StatsTotals> totals = async(() -> activities.totals(userId, todayStart, weekStart));
        CompletableFuture<List<TypeBreakdownRow>> breakdown = async(() -> activities.breakdownByType(userId));
        CompletableFuture<List<LocalDate>> trainingDays = async(() -> activities.findDistinctTrainingDays(userId));
        CompletableFuture<List<DailyCalories>> daily =
                async(() -> activities.dailyCalories(userId, weekStart, tomorrowStart));
        CompletableFuture<Optional<UserProfile>> profile = profiles.findAsync(userId); // non-blocking HTTP

        try {
            CompletableFuture.allOf(totals, breakdown, trainingDays, daily, profile)
                    .orTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                    .join();
        } catch (CompletionException e) {
            // join() wraps the task's exception; rethrow the real one so the error handler
            // maps it (a TimeoutException becomes a 504).
            throw unwrap(e);
        }

        // Every future is complete here, so join() returns immediately.
        return assemble(totals.join(), breakdown.join(), trainingDays.join(), daily.join(),
                profile.join().orElse(UserProfile.UNKNOWN), today);
    }

    private ActivityStats assemble(StatsTotals totals, List<TypeBreakdownRow> breakdown, List<LocalDate> days,
                                   List<DailyCalories> daily, UserProfile profile, LocalDate today) {
        long sessions = totals.sessions();
        StreakCalculator.Streaks streaks = StreakCalculator.calculate(days, today);
        Integer goal = profile.dailyCalorieGoal();

        return new ActivityStats(
                sessions,
                totals.calories(),
                totals.minutes(),
                streaks.current(),
                streaks.longest(),
                average(totals.calories(), sessions),
                average(totals.minutes(), sessions),
                totals.caloriesToday(),
                totals.caloriesThisWeek(),
                totals.stepsToday(),
                goal,
                goal != null && goal > 0 ? Math.round(totals.caloriesToday() * 100.0 / goal) / 100.0 : null,
                breakdown.stream()
                        .map(row -> new TypeBreakdown(row.type().name(), row.sessions(), row.calories(), row.minutes()))
                        .toList(),
                lastSevenDays(daily, today));
    }

    /** Seven entries, oldest first, zero-filled so the client can chart it directly. */
    private static Map<String, Long> lastSevenDays(List<DailyCalories> daily, LocalDate today) {
        Map<LocalDate, Long> byDay = daily.stream()
                .collect(Collectors.toMap(DailyCalories::day, DailyCalories::calories, Long::sum));
        Map<String, Long> series = new LinkedHashMap<>(); // keeps insertion order for the JSON
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            series.put(day.format(DateTimeFormatter.ISO_LOCAL_DATE), byDay.getOrDefault(day, 0L));
        }
        return series;
    }

    private <T> CompletableFuture<T> async(Supplier<T> query) {
        return CompletableFuture.supplyAsync(query, executor);
    }

    private static RuntimeException unwrap(CompletionException e) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        return cause instanceof RuntimeException runtime ? runtime : new CompletionException(cause);
    }

    private static double average(long total, long count) {
        return count > 0 ? Math.round((double) total / count * 10.0) / 10.0 : 0.0;
    }
}
