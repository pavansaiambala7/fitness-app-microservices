package com.fitness.common.http;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Stops calling a service that keeps failing, and probes it again after a pause.
 *
 * <pre>
 *            N consecutive failures              pause elapsed
 *   CLOSED ------------------------> OPEN ----------------------> HALF_OPEN
 *     ^                               ^                              |
 *     |          trial call fails     |                              |
 *     |       --------------------------------------------------------
 *     |          trial call succeeds                                 |
 *     -----------------------------------------------------------------
 * </pre>
 *
 * Without one, every request during a user-service outage waits out the full request timeout
 * before falling back - holding a thread for three seconds per request. With one, after a few
 * failures callers fall back immediately, and a single trial request per pause checks whether
 * the service is back.
 *
 * <h2>Lock-free</h2>
 * The state is an immutable record held in an {@link AtomicReference}. Each transition reads
 * the current state, computes the next one and installs it with {@code compareAndSet}, which
 * succeeds only if no other thread changed the state in between; otherwise it retries with the
 * fresh state. That is how exactly one thread wins the OPEN -> HALF_OPEN transition and becomes
 * the probe, while every other thread keeps failing fast - no lock, no thread ever blocked.
 */
public final class CircuitBreaker {

    sealed interface State permits Closed, Open, HalfOpen {
    }

    record Closed(int consecutiveFailures) implements State {
    }

    record Open(Instant until) implements State {
    }

    /** One trial call is in flight; everyone else is still turned away. */
    record HalfOpen() implements State {
    }

    private final String name;
    private final int failureThreshold;
    private final Duration openDuration;
    private final Clock clock;
    private final AtomicReference<State> state = new AtomicReference<>(new Closed(0));

    public CircuitBreaker(String name, int failureThreshold, Duration openDuration, Clock clock) {
        if (failureThreshold < 1) {
            throw new IllegalArgumentException("failureThreshold must be at least 1");
        }
        this.name = name;
        this.failureThreshold = failureThreshold;
        this.openDuration = openDuration;
        this.clock = clock;
    }

    /** True if the caller may make the call now. */
    public boolean tryAcquire() {
        while (true) {
            State current = state.get();
            switch (current) {
                case Closed closed -> {
                    return true;
                }
                case HalfOpen halfOpen -> {
                    return false;
                }
                case Open open -> {
                    if (clock.instant().isBefore(open.until())) {
                        return false;
                    }
                    if (state.compareAndSet(current, new HalfOpen())) {
                        return true; // this thread is the probe
                    }
                    // Another thread changed the state first: loop and re-read it.
                }
            }
        }
    }

    public void onSuccess() {
        state.set(new Closed(0));
    }

    public void onFailure() {
        while (true) {
            State current = state.get();
            State next = switch (current) {
                case Closed closed -> closed.consecutiveFailures() + 1 >= failureThreshold
                        ? new Open(clock.instant().plus(openDuration))
                        : new Closed(closed.consecutiveFailures() + 1);
                case HalfOpen halfOpen -> new Open(clock.instant().plus(openDuration));
                case Open open -> open; // already open: nothing to record
            };
            if (next == current || state.compareAndSet(current, next)) {
                return;
            }
        }
    }

    public String name() {
        return name;
    }

    /** CLOSED, OPEN or HALF_OPEN - for logs and health output. */
    public String stateName() {
        return switch (state.get()) {
            case Closed closed -> "CLOSED";
            case Open open -> "OPEN";
            case HalfOpen halfOpen -> "HALF_OPEN";
        };
    }
}
