package com.fitness.activityservice.client;

import com.fitness.common.http.HttpOutcome;
import com.fitness.common.http.ServiceHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Fetches user profiles from the user service, with a short-lived cache in front.
 *
 * <h2>Single flight</h2>
 * The cache stores a {@link CompletableFuture}, not a finished value. When the dashboard
 * fires five requests at once for a user whose profile is not cached, the first creates the
 * future and starts one HTTP call; the other four find that same future in the map and wait
 * on it. One upstream call instead of five - the "memoizer" pattern from <i>Java Concurrency
 * in Practice</i>.
 *
 * <h2>Why {@code compute} is safe here</h2>
 * {@link ConcurrentHashMap#compute} holds a lock on the key's bin while the function runs,
 * so the function must be quick and must not touch the map. It only <em>starts</em> a
 * non-blocking request ({@code sendAsync}) and returns, so the lock is held for microseconds.
 * Completion handling that removes failed entries runs asynchronously for the same reason:
 * running it inline could re-enter the map from inside {@code compute}, which
 * {@code ConcurrentHashMap} rejects with "Recursive update".
 *
 * <h2>What is cached</h2>
 * Found and not-found are cached for the TTL. Failures are not: a user service that was down
 * for two seconds must not leave every user without a profile for a minute.
 */
public class UserProfileClient {

    private static final Logger log = LoggerFactory.getLogger(UserProfileClient.class);

    private final ServiceHttpClient http;
    private final Clock clock;
    private final Duration ttl;
    private final ConcurrentMap<String, Entry> cache = new ConcurrentHashMap<>();

    public UserProfileClient(ServiceHttpClient http, Clock clock, Duration ttl) {
        this.http = http;
        this.clock = clock;
        this.ttl = ttl;
    }

    /** Non-blocking lookup. Never completes exceptionally: failures yield an empty Optional. */
    public CompletableFuture<Optional<UserProfile>> findAsync(String userId) {
        Instant now = clock.instant();
        Entry entry = cache.compute(userId, (id, existing) ->
                existing != null && existing.isFreshAt(now) ? existing : load(id, now));
        return entry.result().thenApply(LoadResult::profile);
    }

    /** Blocking convenience. Bounded by the HTTP client's request timeout. */
    public UserProfile findOrUnknown(String userId) {
        return findAsync(userId).join().orElse(UserProfile.UNKNOWN);
    }

    private Entry load(String userId, Instant now) {
        CompletableFuture<LoadResult> result = http.getAsync("/api/users/{id}", UserProfile.class, userId)
                .thenApply(UserProfileClient::toLoadResult);
        Entry entry = new Entry(result, now.plus(ttl));
        result.thenAcceptAsync(outcome -> {
            if (!outcome.cacheable()) {
                // remove(key, value): only if the map still holds *this* entry, not a newer one.
                cache.remove(userId, entry);
            }
        });
        return entry;
    }

    private static LoadResult toLoadResult(HttpOutcome<UserProfile> outcome) {
        // Record deconstruction patterns in a switch (Java 21), exhaustive over the sealed type.
        return switch (outcome) {
            case HttpOutcome.Success<UserProfile>(UserProfile profile) -> new LoadResult(Optional.of(profile), true);
            case HttpOutcome.NotFound<UserProfile> notFound -> new LoadResult(Optional.empty(), true);
            case HttpOutcome.Failure<UserProfile>(int status, String reason, Throwable cause) -> {
                log.warn("Profile lookup failed ({}), continuing with defaults", reason);
                yield new LoadResult(Optional.empty(), false);
            }
        };
    }

    /** Drops expired entries so the map does not grow with every user ever seen. */
    @Scheduled(fixedDelayString = "PT1M")
    public void evictExpired() {
        Instant now = clock.instant();
        cache.values().removeIf(entry -> !entry.isFreshAt(now));
    }

    int cachedEntries() {
        return cache.size();
    }

    private record Entry(CompletableFuture<LoadResult> result, Instant expiresAt) {
        boolean isFreshAt(Instant now) {
            return now.isBefore(expiresAt);
        }
    }

    private record LoadResult(Optional<UserProfile> profile, boolean cacheable) {
    }
}
