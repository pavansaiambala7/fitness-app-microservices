package com.fitness.gateway.ratelimit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketTest {

    /** A nanosecond clock the test moves by hand. */
    private final AtomicLong nanos = new AtomicLong(1_000_000_000L);

    @Test
    @DisplayName("A full bucket allows a burst of `capacity`, then refuses with the wait until the next token")
    void burstThenRefuse() {
        TokenBucket bucket = new TokenBucket(3, 3, Duration.ofSeconds(60), nanos::get);

        assertThat(bucket.tryConsume().allowed()).isTrue();
        assertThat(bucket.tryConsume().allowed()).isTrue();
        TokenBucket.Decision last = bucket.tryConsume();
        assertThat(last.allowed()).isTrue();
        assertThat(last.remaining()).isZero();

        TokenBucket.Decision refused = bucket.tryConsume();
        assertThat(refused.allowed()).isFalse();
        // 3 tokens per 60 s = one every 20 s.
        assertThat(Duration.ofNanos(refused.retryAfterNanos())).isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    @DisplayName("Tokens come back continuously, and never beyond capacity")
    void refill() {
        TokenBucket bucket = new TokenBucket(3, 3, Duration.ofSeconds(60), nanos::get);
        for (int i = 0; i < 3; i++) {
            bucket.tryConsume();
        }

        nanos.addAndGet(Duration.ofSeconds(20).toNanos());
        assertThat(bucket.tryConsume().allowed()).isTrue();
        assertThat(bucket.tryConsume().allowed()).isFalse();

        nanos.addAndGet(Duration.ofHours(1).toNanos());
        assertThat(bucket.isFull()).isTrue();
        assertThat(bucket.tryConsume().remaining()).isEqualTo(2);
    }

    @Test
    @DisplayName("Under contention exactly `capacity` requests succeed - no token is spent twice")
    void noDoubleSpendUnderContention() throws Exception {
        TokenBucket bucket = new TokenBucket(100, 1, Duration.ofDays(1), nanos::get); // effectively no refill
        int threads = 16;
        int attemptsPerThread = 50;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            results.add(pool.submit(() -> {
                go.await();
                int allowed = 0;
                for (int i = 0; i < attemptsPerThread; i++) {
                    if (bucket.tryConsume().allowed()) {
                        allowed++;
                    }
                }
                return allowed;
            }));
        }
        go.countDown();

        int totalAllowed = 0;
        for (Future<Integer> result : results) {
            totalAllowed += result.get();
        }
        pool.shutdown();
        assertThat(totalAllowed).isEqualTo(100);
    }

    @Test
    @DisplayName("A clock read that goes backwards does not drain the bucket")
    void clockSkewIsClamped() {
        TokenBucket bucket = new TokenBucket(3, 3, Duration.ofSeconds(60), nanos::get);
        bucket.tryConsume();
        nanos.addAndGet(-5_000_000_000L);

        assertThat(bucket.tryConsume().remaining()).isEqualTo(1);
    }
}
