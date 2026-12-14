package com.fitness.gateway.ratelimit;

import com.fitness.common.error.ErrorCode;
import com.fitness.common.error.ProblemResponseWriter;
import com.fitness.common.error.Problems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Applies the {@link RateLimiter} to every request that got past security.
 *
 * <p>Registered after Spring Security's filter chain, so the caller's verified user id is known:
 * keying on identity rather than IP is what makes the limit fair - everyone behind one office
 * NAT or mobile carrier shares an IP. Unauthenticated requests reach this filter only on public
 * paths (login, register), and those are keyed by IP: that is what slows down password guessing.
 *
 * <p>The IP is {@code getRemoteAddr()}, the TCP peer. {@code X-Forwarded-For} is ignored: any
 * client can set it, and trusting it would let an attacker pick a fresh "IP" per request.
 * Behind a trusted proxy, Boot's {@code server.forward-headers-strategy} is the place to opt in.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter limiter;
    private final ProblemResponseWriter writer;

    public RateLimitFilter(RateLimiter limiter, ProblemResponseWriter writer) {
        this.limiter = limiter;
        this.writer = writer;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Preflight carries no credentials and triggers no downstream work.
        return !limiter.enabled() || "OPTIONS".equals(request.getMethod())
                || request.getRequestURI().startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean authenticated = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
        String key = authenticated ? "user:" + auth.getName() : "ip:" + request.getRemoteAddr();

        RateLimiter.Limited result = limiter.check(key, authenticated, request.getRequestURI());
        response.setHeader("X-RateLimit-Limit", String.valueOf(result.limit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.decision().remaining()));

        if (result.decision().allowed()) {
            chain.doFilter(request, response);
            return;
        }
        // Whole seconds, rounded up: telling a client to retry in 0 seconds invites a hot loop.
        long retryAfter = Math.max(1, (result.decision().retryAfterNanos() + 999_999_999L) / 1_000_000_000L);
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter));
        ProblemDetail problem = Problems.of(ErrorCode.RATE_LIMITED,
                "Rate limit exceeded. Retry in " + retryAfter + " seconds.", request.getRequestURI());
        problem.setProperty("retryAfterSeconds", retryAfter);
        writer.write(response, problem);
    }
}
