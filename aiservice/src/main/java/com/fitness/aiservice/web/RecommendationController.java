package com.fitness.aiservice.web;

import com.fitness.aiservice.recommendation.PendingRecommendations;
import com.fitness.aiservice.recommendation.RecommendationResponse;
import com.fitness.aiservice.recommendation.RecommendationService;
import com.fitness.common.web.CurrentUser;
import com.fitness.common.web.UserContext;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

import java.time.Duration;
import java.util.List;

/**
 * Recommendations of the authenticated caller. The old {@code X-User-ID} header is gone: the
 * user id comes from the JWT this service validates itself.
 */
@RestController
@RequestMapping("/api/recommendations")
public class RecommendationController {

    private final RecommendationService recommendations;
    private final PendingRecommendations pending;

    public RecommendationController(RecommendationService recommendations, PendingRecommendations pending) {
        this.recommendations = recommendations;
        this.pending = pending;
    }

    @GetMapping("/me")
    public List<RecommendationResponse> mine(
            @CurrentUser UserContext user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return recommendations.forUser(user.userId(), page, size);
    }

    /**
     * The recommendation for one activity: 200 when it exists, 202 while it is being generated.
     *
     * <p>With {@code waitSeconds > 0} this is a long poll: the request is parked (see
     * {@link PendingRecommendations}) until the recommendation is stored or the wait elapses.
     * The waiter is registered <em>before</em> the database lookup. The other order has a gap:
     * a recommendation committed between the lookup and the registration would be missed, and
     * the client would wait out the full timeout for something that already exists.
     */
    @GetMapping("/activity/{activityId}")
    public DeferredResult<ResponseEntity<?>> forActivity(
            @CurrentUser UserContext user,
            @PathVariable String activityId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(value = 30, message = "waitSeconds must be at most 30")
            int waitSeconds) {

        long timeoutMillis = Duration.ofSeconds(Math.max(waitSeconds, 1)).toMillis();
        DeferredResult<ResponseEntity<?>> result = new DeferredResult<>(timeoutMillis, () -> stillPending(activityId));
        if (waitSeconds > 0) {
            pending.register(user.userId(), activityId, result);
        }
        recommendations.forActivity(user.userId(), activityId).ifPresentOrElse(
                found -> result.setResult(ResponseEntity.ok(found)),
                () -> {
                    if (waitSeconds == 0) {
                        result.setResult(stillPending(activityId));
                    }
                });
        return result;
    }

    private static ResponseEntity<PendingResponse> stillPending(String activityId) {
        return ResponseEntity.accepted().body(new PendingResponse("PENDING", activityId,
                "The recommendation is generated asynchronously shortly after the activity is logged."));
    }

    public record PendingResponse(String status, String activityId, String detail) {
    }
}
