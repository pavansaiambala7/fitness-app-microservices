package com.fitness.gateway.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token-bucket rate limiting at the edge, backed by Bucket4j.
 *
 * <p>Ordering matters. This runs <em>after</em> Spring Security (whose filter
 * chain sits at order -100) so that the caller's verified JWT subject is
 * available as the bucket key. Keying on identity rather than IP is what makes
 * the limit meaningful: everyone behind one corporate NAT or mobile carrier
 * shares an IP and would otherwise exhaust each other's budget. Unauthenticated
 * traffic never reaches here - Spring Security rejects it with a cheap 401 - so
 * the IP fallback only covers permitted anonymous paths.
 *
 * <p>Buckets live in a local map, so each gateway instance enforces its own
 * budget. That is correct for a single instance and approximately correct for a
 * few; past that, swap {@link Bucket} for a distributed backend (Bucket4j has
 * Redis and Hazelcast bindings) without changing anything else here.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 20)
@Slf4j
@RequiredArgsConstructor
public class RateLimitFilter implements WebFilter {

    private static final String HEADER_LIMIT = "X-RateLimit-Limit";
    private static final String HEADER_REMAINING = "X-RateLimit-Remaining";
    private static final String HEADER_RESET = "X-RateLimit-Reset";

    private final RateLimitProperties properties;

    /**
     * Bucket per (key, tier). Bounded only by the number of distinct callers; for
     * an unbounded public edge this should be a size-capped cache with expiry.
     */
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!properties.isEnabled()) {
            return chain.filter(exchange);
        }

        ServerHttpRequest request = exchange.getRequest();

        // Preflight carries no credentials and triggers no downstream work.
        if (org.springframework.http.HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        String path = request.getPath().value();

        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(Authentication::isAuthenticated)
                .map(Authentication::getName)
                .defaultIfEmpty(anonymousKey(request))
                .flatMap(principal -> applyLimit(exchange, chain, principal, path));
    }

    private Mono<Void> applyLimit(ServerWebExchange exchange, WebFilterChain chain,
                                  String principal, String path) {
        boolean anonymous = principal.startsWith("ip:");
        RateLimitProperties.Tier tier = resolveTier(path, anonymous);
        String bucketKey = principal + "|" + tierKey(path, anonymous);

        Bucket bucket = buckets.computeIfAbsent(bucketKey, key -> newBucket(tier));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

        HttpHeaders headers = exchange.getResponse().getHeaders();
        headers.set(HEADER_LIMIT, String.valueOf(tier.getCapacity()));
        headers.set(HEADER_REMAINING, String.valueOf(Math.max(probe.getRemainingTokens(), 0)));

        if (probe.isConsumed()) {
            return chain.filter(exchange);
        }

        long retryAfterSeconds = Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds());
        headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        headers.set(HEADER_RESET, String.valueOf(retryAfterSeconds));

        log.debug("Rate limit hit for {} on {} - retry in {}s", principal, path, retryAfterSeconds);
        return tooManyRequests(exchange, path, retryAfterSeconds);
    }

    private Bucket newBucket(RateLimitProperties.Tier tier) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(tier.getCapacity())
                // Greedy refill drips tokens back continuously rather than all at once
                // on a period boundary, which avoids a thundering herd at each tick.
                .refillGreedy(tier.getRefillTokens(), Duration.ofSeconds(tier.getRefillPeriodSeconds()))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    /** Longest matching path prefix wins, so a specific route beats a general one. */
    private RateLimitProperties.Tier resolveTier(String path, boolean anonymous) {
        return properties.getRoutes().entrySet().stream()
                .filter(entry -> path.startsWith(entry.getKey()))
                .max(Comparator.comparingInt(entry -> entry.getKey().length()))
                .map(Map.Entry::getValue)
                .orElse(anonymous ? properties.getAnonymousTier() : properties.getDefaultTier());
    }

    private String tierKey(String path, boolean anonymous) {
        return properties.getRoutes().keySet().stream()
                .filter(path::startsWith)
                .max(Comparator.comparingInt(String::length))
                .orElse(anonymous ? "anonymous" : "default");
    }

    /**
     * X-Forwarded-For is only trustworthy behind a proxy that overwrites it. Taking
     * the first entry is standard, but note a direct client can forge it - which is
     * why the authenticated key above is preferred wherever one exists.
     */
    private String anonymousKey(ServerHttpRequest request) {
        String forwarded = request.getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return "ip:" + forwarded.split(",")[0].trim();
        }
        // getAddress() is null for an unresolved socket address, so guard both hops.
        if (request.getRemoteAddress() != null && request.getRemoteAddress().getAddress() != null) {
            return "ip:" + request.getRemoteAddress().getAddress().getHostAddress();
        }
        return "ip:unknown";
    }

    private Mono<Void> tooManyRequests(ServerWebExchange exchange, String path, long retryAfterSeconds) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        String body = String.format(
                "{\"timestamp\":\"%s\",\"status\":429,\"error\":\"Too Many Requests\","
                        + "\"message\":\"Rate limit exceeded. Retry in %d seconds.\",\"path\":\"%s\"}",
                java.time.Instant.now(), retryAfterSeconds, path);

        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
