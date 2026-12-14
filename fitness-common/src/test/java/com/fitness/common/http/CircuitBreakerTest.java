package com.fitness.common.http;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class CircuitBreakerTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
    private final CircuitBreaker breaker = new CircuitBreaker("test", 3, Duration.ofSeconds(30), clock);

    @Test
    @DisplayName("Opens after the threshold of consecutive failures; a success resets the count")
    void opensAfterThreshold() {
        breaker.onFailure();
        breaker.onFailure();
        breaker.onSuccess(); // resets
        breaker.onFailure();
        breaker.onFailure();
        assertThat(breaker.stateName()).isEqualTo("CLOSED");

        breaker.onFailure();
        assertThat(breaker.stateName()).isEqualTo("OPEN");
        assertThat(breaker.tryAcquire()).isFalse();
    }

    @Test
    @DisplayName("After the pause one trial call goes through; its success closes the circuit")
    void halfOpenTrialSucceeds() {
        open();
        clock.advance(Duration.ofSeconds(31));

        assertThat(breaker.tryAcquire()).isTrue();
        assertThat(breaker.stateName()).isEqualTo("HALF_OPEN");
        assertThat(breaker.tryAcquire()).as("only one trial at a time").isFalse();

        breaker.onSuccess();
        assertThat(breaker.stateName()).isEqualTo("CLOSED");
        assertThat(breaker.tryAcquire()).isTrue();
    }

    @Test
    @DisplayName("A failed trial reopens the circuit for another full pause")
    void halfOpenTrialFails() {
        open();
        clock.advance(Duration.ofSeconds(31));
        assertThat(breaker.tryAcquire()).isTrue();

        breaker.onFailure();
        assertThat(breaker.stateName()).isEqualTo("OPEN");
        clock.advance(Duration.ofSeconds(20));
        assertThat(breaker.tryAcquire()).isFalse();
    }

    @Test
    @DisplayName("When many threads race after the pause, exactly one becomes the probe")
    void singleProbeUnderContention() throws Exception {
        open();
        clock.advance(Duration.ofSeconds(31));

        int threads = 32;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> attempts = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            attempts.add(pool.submit(() -> {
                go.await();
                return breaker.tryAcquire();
            }));
        }
        go.countDown();

        int admitted = 0;
        for (Future<Boolean> attempt : attempts) {
            admitted += attempt.get() ? 1 : 0;
        }
        pool.shutdown();
        assertThat(admitted).isEqualTo(1);
    }

    private void open() {
        for (int i = 0; i < 3; i++) {
            breaker.onFailure();
        }
    }

    static final class MutableClock extends Clock {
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
