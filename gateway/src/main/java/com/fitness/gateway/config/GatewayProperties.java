package com.fitness.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Gateway settings, bound from {@code gateway.*} through constructors. */
@ConfigurationProperties("gateway")
public record GatewayProperties(@DefaultValue Cors cors, @DefaultValue RateLimit rateLimit) {

    public record Cors(@DefaultValue({"http://localhost:5173", "http://localhost:3000"}) List<String> allowedOrigins) {
    }

    /**
     * @param defaultTier   any authenticated caller, keyed by user id
     * @param anonymousTier callers without a token (only public paths), keyed by client IP
     * @param routes        path-prefix overrides; the longest matching prefix wins
     */
    public record RateLimit(
            @DefaultValue("true") boolean enabled,
            Tier defaultTier,
            Tier anonymousTier,
            Map<String, Tier> routes) {

        /** Defaults for absent tiers, applied in the compact constructor. */
        public RateLimit {
            defaultTier = defaultTier != null ? defaultTier : new Tier(120, 120, Duration.ofMinutes(1));
            anonymousTier = anonymousTier != null ? anonymousTier : new Tier(30, 30, Duration.ofMinutes(1));
            routes = routes == null ? Map.of() : Map.copyOf(routes);
        }
    }

    /** A bucket of {@code capacity} tokens refilled by {@code refillTokens} every {@code refillPeriod}. */
    public record Tier(long capacity, long refillTokens, Duration refillPeriod) {
    }
}
