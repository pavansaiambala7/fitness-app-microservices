package com.fitness.common.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The token a service presents when it calls another service on its own behalf - for example
 * the AI service fetching a profile while processing a RabbitMQ message, where there is no
 * user token to forward.
 *
 * <p>It is signed locally with the shared secret, with subject {@code service:<name>} and the
 * {@code SERVICE} role, and lives five minutes.
 *
 * <h2>Thread safety</h2>
 * Many threads ask for a token at once. The cached token sits in a {@code volatile} field, so
 * reads need no lock. Only when it is missing or about to expire does a thread take the lock,
 * and it checks again after acquiring it (double-checked locking), so twenty threads noticing
 * expiry together produce one new token, not twenty.
 */
public class SelfSignedServiceTokenProvider implements ServiceTokenProvider {

    public static final String SERVICE_ROLE = "SERVICE";

    /** Renew this long before expiry, so a token never expires between signing and use. */
    private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofSeconds(30);

    private final TokenIssuer issuer;
    private final String serviceName;
    private final Duration ttl;
    private final Clock clock;

    private final ReentrantLock renewLock = new ReentrantLock();
    private volatile TokenIssuer.IssuedToken cached;

    public SelfSignedServiceTokenProvider(TokenIssuer issuer, String serviceName, Duration ttl, Clock clock) {
        this.issuer = issuer;
        this.serviceName = serviceName;
        this.ttl = ttl;
        this.clock = clock;
    }

    @Override
    public String currentToken() {
        TokenIssuer.IssuedToken token = cached;          // one volatile read
        if (isUsable(token)) {
            return token.value();
        }
        renewLock.lock();
        try {
            token = cached;                              // re-check: another thread may have renewed
            if (!isUsable(token)) {
                token = issuer.issue("service:" + serviceName, List.of(SERVICE_ROLE), Map.of(), ttl);
                cached = token;                          // volatile write publishes it to all threads
            }
            return token.value();
        } finally {
            renewLock.unlock();
        }
    }

    private boolean isUsable(TokenIssuer.IssuedToken token) {
        return token != null && clock.instant().isBefore(token.expiresAt().minus(RENEW_BEFORE_EXPIRY));
    }

    Instant cachedExpiry() {
        TokenIssuer.IssuedToken token = cached;
        return token == null ? null : token.expiresAt();
    }
}
