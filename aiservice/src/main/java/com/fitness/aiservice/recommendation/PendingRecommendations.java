package com.fitness.aiservice.recommendation;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.context.request.async.DeferredResult;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Clients waiting for a recommendation that does not exist yet - the server side of a long poll.
 *
 * <h2>How it works</h2>
 * The controller returns a {@link DeferredResult} instead of a value. Spring MVC releases the
 * request thread back to the container but keeps the HTTP connection open (Servlet async). When
 * the recommendation is stored, {@link #onCreated} completes the result from the RabbitMQ
 * listener's thread and Spring writes the response. If nothing arrives in time, the result's
 * timeout fires and the client gets 202 "still pending". One request waits up to 25 seconds
 * instead of the browser polling every 3 seconds, and no thread is held while waiting.
 *
 * <h2>Concurrency</h2>
 * Registration, completion and timeout run on different threads. Each change to a key's set
 * happens inside {@code ConcurrentHashMap.compute}, which is atomic per key, so a waiter cannot
 * be added to a set at the same moment that set is being removed - which would lose the waiter.
 */
@Component
public class PendingRecommendations {

    private final ConcurrentMap<Key, Set<DeferredResult<ResponseEntity<?>>>> waiting = new ConcurrentHashMap<>();

    private record Key(String userId, String activityId) {
    }

    public void register(String userId, String activityId, DeferredResult<ResponseEntity<?>> result) {
        Key key = new Key(userId, activityId);
        waiting.compute(key, (k, set) -> {
            Set<DeferredResult<ResponseEntity<?>>> waiters = set != null ? set : ConcurrentHashMap.newKeySet();
            waiters.add(result);
            return waiters;
        });
        // Runs on result, timeout or error alike: never leave a finished waiter in the map.
        result.onCompletion(() -> waiting.computeIfPresent(key, (k, set) -> {
            set.remove(result);
            return set.isEmpty() ? null : set; // returning null removes the mapping
        }));
    }

    /** AFTER_COMMIT: a client that is told "ready" can immediately read the row. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCreated(RecommendationCreatedEvent event) {
        RecommendationResponse recommendation = event.recommendation();
        Set<DeferredResult<ResponseEntity<?>>> waiters =
                waiting.remove(new Key(recommendation.userId(), recommendation.activityId()));
        if (waiters != null) {
            waiters.forEach(waiter -> waiter.setResult(ResponseEntity.ok(recommendation)));
        }
    }

    int waitingCount() {
        return waiting.values().stream().mapToInt(Set::size).sum();
    }
}
