package com.fitness.gateway.ratelimit;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rate-limit configuration.
 *
 * <p>Each tier is a token bucket: {@code capacity} tokens that refill at
 * {@code refillTokens} per {@code refillPeriodSeconds}. Capacity is the burst a
 * caller may spend at once; the refill rate is the sustained throughput. Setting
 * capacity above the refill rate is deliberate - a dashboard that fires several
 * requests on page load should not be throttled, while a client looping on an
 * endpoint should be.
 */
@Data
@ConfigurationProperties(prefix = "gateway.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;

    /** Applies to every authenticated caller not matched by a route override. */
    private Tier defaultTier = new Tier(120, 120, 60);

    /** Callers with no verified identity yet, keyed by client IP. */
    private Tier anonymousTier = new Tier(30, 30, 60);

    /**
     * Path-prefix overrides, longest prefix wins. Used to give expensive endpoints
     * (anything that reaches the LLM or re-embeds the knowledge base) their own,
     * much tighter budget.
     */
    private Map<String, Tier> routes = new LinkedHashMap<>();

    @Data
    public static class Tier {
        private long capacity;
        private long refillTokens;
        private long refillPeriodSeconds;

        public Tier() {
        }

        public Tier(long capacity, long refillTokens, long refillPeriodSeconds) {
            this.capacity = capacity;
            this.refillTokens = refillTokens;
            this.refillPeriodSeconds = refillPeriodSeconds;
        }
    }
}
