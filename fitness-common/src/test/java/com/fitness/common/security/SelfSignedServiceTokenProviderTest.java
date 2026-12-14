package com.fitness.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class SelfSignedServiceTokenProviderTest {

    private static final SecretKey KEY = new SecretKeySpec(Base64.getDecoder().decode(
            "dGVzdC1vbmx5LXNlY3JldC1uZXZlci11c2Utb3V0c2lkZS10ZXN0cy0wMTIzNDU2Nzg5"), "HmacSHA256");

    private final MutableClock clock = new MutableClock(Instant.now());

    /** Counts how often a token is actually signed. */
    private final class CountingIssuer extends TokenIssuer {
        final AtomicInteger issued = new AtomicInteger();

        CountingIssuer() {
            super(new NimbusJwtEncoder(new ImmutableSecret<>(KEY)), "fitness-platform", clock);
        }

        @Override
        public IssuedToken issue(String subject, Collection<String> roles, Map<String, Object> extraClaims, Duration ttl) {
            issued.incrementAndGet();
            sleep(50); // widen the race window
            return super.issue(subject, roles, extraClaims, ttl);
        }
    }

    @Test
    @DisplayName("The token is a valid HS256 JWT for service:<name> with the SERVICE role")
    void tokenShape() {
        String token = new SelfSignedServiceTokenProvider(new CountingIssuer(), "ai-service", Duration.ofMinutes(5), clock)
                .currentToken();

        Jwt jwt = NimbusJwtDecoder.withSecretKey(KEY).macAlgorithm(MacAlgorithm.HS256).build().decode(token);
        assertThat(jwt.getSubject()).isEqualTo("service:ai-service");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("SERVICE");
    }

    @Test
    @DisplayName("Twenty threads asking at once cause exactly one signing")
    void singleSigningUnderConcurrency() throws Exception {
        CountingIssuer issuer = new CountingIssuer();
        SelfSignedServiceTokenProvider provider =
                new SelfSignedServiceTokenProvider(issuer, "ai-service", Duration.ofMinutes(5), clock);
        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return provider.currentToken();
            }));
        }
        go.countDown();

        String first = results.get(0).get();
        for (Future<String> result : results) {
            assertThat(result.get()).isEqualTo(first);
        }
        pool.shutdown();
        assertThat(issuer.issued).hasValue(1);
    }

    @Test
    @DisplayName("A cached token is reused, then renewed shortly before it expires")
    void renewsNearExpiry() {
        CountingIssuer issuer = new CountingIssuer();
        SelfSignedServiceTokenProvider provider =
                new SelfSignedServiceTokenProvider(issuer, "ai-service", Duration.ofMinutes(5), clock);

        provider.currentToken();
        clock.advance(Duration.ofMinutes(4));
        provider.currentToken();
        assertThat(issuer.issued).hasValue(1);

        clock.advance(Duration.ofSeconds(40)); // inside the 30-second renewal margin
        provider.currentToken();
        assertThat(issuer.issued).hasValue(2);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant start) {
            now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
