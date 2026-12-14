package com.fitness.gateway.ratelimit;

import com.fitness.gateway.config.GatewayProperties;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.LongSupplier;

/**
 * One {@link TokenBucket} per (caller, tier).
 *
 * <p>{@code computeIfAbsent} on a {@link ConcurrentHashMap} creates a missing bucket atomically:
 * two first requests from the same caller get the same bucket, never two. The factory only
 * constructs an object, so the bin lock it holds is brief.
 *
 * <p>Buckets are in memory, so each gateway instance enforces its own budget - exact for one
 * instance, approximate for a few. A shared store (Redis) is the next step beyond that.
 */
public class RateLimiter {

    private final GatewayProperties.RateLimit settings;
    private final LongSupplier nanoClock;
    private final ConcurrentMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public RateLimiter(GatewayProperties.RateLimit settings, LongSupplier nanoClock) {
        this.settings = settings;
        this.nanoClock = nanoClock;
    }

    public boolean enabled() {
        return settings.enabled();
    }

    public Limited check(String callerKey, boolean authenticated, String path) {
        Map.Entry<String, GatewayProperties.Tier> route = settings.routes().entrySet().stream()
                .filter(entry -> path.startsWith(entry.getKey()))
                .max(Comparator.comparingInt(entry -> entry.getKey().length()))
                .orElse(null);
        GatewayProperties.Tier tier = route != null ? route.getValue()
                : authenticated ? settings.defaultTier() : settings.anonymousTier();
        String tierName = route != null ? route.getKey() : authenticated ? "default" : "anonymous";

        TokenBucket bucket = buckets.computeIfAbsent(callerKey + "|" + tierName,
                key -> new TokenBucket(tier.capacity(), tier.refillTokens(), tier.refillPeriod(), nanoClock));
        return new Limited(bucket.tryConsume(), tier.capacity());
    }

    /**
     * Drops buckets that have refilled completely: a full bucket behaves exactly like a new one,
     * so removing it changes nothing except memory. Without this the map would hold one entry
     * per caller ever seen. {@code values().removeIf} is safe on a ConcurrentHashMap while other
     * threads use it; at worst a caller mid-request gets one token from a just-removed bucket.
     */
    @Scheduled(fixedDelayString = "PT1M")
    public void evictIdleBuckets() {
        buckets.values().removeIf(TokenBucket::isFull);
    }

    int bucketCount() {
        return buckets.size();
    }

    public record Limited(TokenBucket.Decision decision, long limit) {
    }
}
