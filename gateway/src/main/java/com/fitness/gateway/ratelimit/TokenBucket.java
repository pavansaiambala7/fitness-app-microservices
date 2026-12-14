package com.fitness.gateway.ratelimit;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * A token bucket, written without locks.
 *
 * <p>The bucket holds up to {@code capacity} tokens and gains {@code refillTokens} every
 * {@code refillPeriod}, continuously. Each request takes one; when none is left the request is
 * refused and told how long until the next token. Capacity is the burst a client may spend at
 * once, the refill rate its sustained throughput.
 *
 * <h2>Lock-free with compare-and-set</h2>
 * The state (tokens, last refill time) is one immutable record in an {@link AtomicReference}.
 * A consumer reads it, computes the refilled-and-decremented state, and installs it with
 * {@code compareAndSet}. If another thread changed the state in between, the CAS fails and the
 * consumer retries from the fresh state - so concurrent requests can never spend the same token
 * twice, and no thread ever blocks. This replaces the Bucket4j library the gateway used before.
 *
 * <p>The clock is {@code System.nanoTime()}, monotonic: wall-clock time can jump backwards
 * (NTP corrections) and would hand out free tokens. Even so, two threads can read nanoTime in
 * one order and CAS in the other, so elapsed time is clamped at zero.
 */
public final class TokenBucket {

    private record State(double tokens, long refilledAtNanos) {
    }

    /** Result of one attempt. {@code retryAfterNanos} is 0 when the request was allowed. */
    public record Decision(boolean allowed, long remaining, long retryAfterNanos) {
    }

    private final long capacity;
    private final double tokensPerNano;
    private final LongSupplier nanoClock;
    private final AtomicReference<State> state;

    public TokenBucket(long capacity, long refillTokens, Duration refillPeriod, LongSupplier nanoClock) {
        if (capacity < 1 || refillTokens < 1 || refillPeriod.isZero() || refillPeriod.isNegative()) {
            throw new IllegalArgumentException("capacity, refillTokens and refillPeriod must be positive");
        }
        this.capacity = capacity;
        this.tokensPerNano = (double) refillTokens / refillPeriod.toNanos();
        this.nanoClock = nanoClock;
        this.state = new AtomicReference<>(new State(capacity, nanoClock.getAsLong())); // starts full
    }

    public Decision tryConsume() {
        while (true) {
            State current = state.get();
            long now = nanoClock.getAsLong();
            double available = refill(current, now);

            if (available < 1.0) {
                long waitNanos = (long) Math.ceil((1.0 - available) / tokensPerNano);
                return new Decision(false, 0, waitNanos); // nothing to write: the state is unchanged
            }
            State next = new State(available - 1.0, Math.max(now, current.refilledAtNanos()));
            if (state.compareAndSet(current, next)) {
                return new Decision(true, (long) Math.floor(next.tokens()), 0);
            }
            // Lost the race to another thread: loop and recompute from its state.
        }
    }

    /** A full bucket is indistinguishable from a new one, so it can be dropped to save memory. */
    public boolean isFull() {
        return refill(state.get(), nanoClock.getAsLong()) >= capacity;
    }

    public long capacity() {
        return capacity;
    }

    private double refill(State current, long now) {
        long elapsed = Math.max(0, now - current.refilledAtNanos());
        return Math.min(capacity, current.tokens() + elapsed * tokensPerNano);
    }
}
