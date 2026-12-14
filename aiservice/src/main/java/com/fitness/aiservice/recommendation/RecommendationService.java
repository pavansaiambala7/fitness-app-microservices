package com.fitness.aiservice.recommendation;

import com.fitness.aiservice.client.UserProfileClient;
import com.fitness.aiservice.rag.FitnessKnowledgeBaseService;
import com.fitness.aiservice.recommendation.generation.CoachingContext;
import com.fitness.aiservice.recommendation.generation.RecommendationDraft;
import com.fitness.aiservice.recommendation.generation.RecommendationGenerator;
import com.fitness.aiservice.recommendation.generation.RecommendationGenerator.GenerationException;
import com.fitness.aiservice.recommendation.model.AdviceCategory;
import com.fitness.aiservice.recommendation.model.AdviceItem;
import com.fitness.aiservice.recommendation.model.Recommendation;
import com.fitness.common.logging.LogExecutionTime;
import com.fitness.common.messaging.ActivityLoggedMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Generates, stores and reads recommendations.
 *
 * <p>Generation is slow - a Gemini call can take tens of seconds - so it happens <em>before</em>
 * a transaction is opened. Only the INSERT runs in one ({@link TransactionTemplate}), and the
 * "created" event is published inside it so that listeners waiting on it are notified only
 * after the commit, when the row is visible to every reader.
 */
@Service
@LogExecutionTime(thresholdMillis = 10_000)
public class RecommendationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationService.class);
    private static final int MAX_PAGE_SIZE = 50;

    private final RecommendationRepository repository;
    private final FitnessKnowledgeBaseService knowledgeBase;
    private final UserProfileClient profiles;
    private final List<RecommendationGenerator> generators;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;

    public RecommendationService(RecommendationRepository repository, FitnessKnowledgeBaseService knowledgeBase,
                                 UserProfileClient profiles, List<RecommendationGenerator> generators,
                                 ApplicationEventPublisher events, TransactionTemplate transaction) {
        this.repository = repository;
        this.knowledgeBase = knowledgeBase;
        this.profiles = profiles;
        this.generators = List.copyOf(generators); // already sorted by @Order
        this.events = events;
        this.transaction = transaction;
    }

    /**
     * Creates the recommendation for an activity, or returns empty if one exists already
     * (messages are delivered at least once, so the same activity can arrive twice).
     */
    public Optional<RecommendationResponse> createFor(ActivityLoggedMessage activity) {
        if (repository.existsByActivityId(activity.activityId())) {
            return Optional.empty();
        }
        String rag = knowledgeBase.retrieveUnifiedContext(activity.type(), activity.durationMinutes(),
                activity.caloriesBurned());
        CoachingContext context = new CoachingContext(activity, profiles.find(activity.userId()), rag,
                knowledgeBase.isContextGrounded(rag));
        RecommendationDraft draft = generate(context);

        return transaction.execute(status -> {
            Recommendation saved = repository.save(toEntity(activity, draft, context.grounded()));
            RecommendationResponse response = RecommendationResponse.from(saved);
            events.publishEvent(new RecommendationCreatedEvent(response));
            return Optional.of(response);
        });
    }

    @Transactional(readOnly = true)
    public boolean existsFor(String activityId) {
        return repository.existsByActivityId(activityId);
    }

    @Transactional(readOnly = true)
    public List<RecommendationResponse> forUser(String userId, int page, int size) {
        int capped = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(Math.max(page, 0), capped))
                .map(RecommendationResponse::from)
                .getContent();
    }

    @Transactional(readOnly = true)
    public Optional<RecommendationResponse> forActivity(String userId, String activityId) {
        return repository.findByActivityIdAndUserId(activityId, userId).map(RecommendationResponse::from);
    }

    /** First available generator that succeeds. The fallback is last and cannot fail. */
    private RecommendationDraft generate(CoachingContext context) {
        for (RecommendationGenerator generator : generators) {
            if (!generator.isAvailable()) {
                continue;
            }
            try {
                return generator.generate(context);
            } catch (GenerationException e) {
                log.warn("{} failed for activity {}: {}; trying the next generator",
                        generator.getClass().getSimpleName(), context.activity().activityId(), e.getMessage());
            }
        }
        throw new IllegalStateException("No recommendation generator succeeded; the fallback should never fail");
    }

    private static Recommendation toEntity(ActivityLoggedMessage activity, RecommendationDraft draft, boolean grounded) {
        List<AdviceItem> items = new ArrayList<>();
        draft.improvements().forEach(text -> items.add(new AdviceItem(AdviceCategory.IMPROVEMENT, truncate(text))));
        draft.workoutSuggestions().forEach(text -> items.add(new AdviceItem(AdviceCategory.WORKOUT_SUGGESTION, truncate(text))));
        draft.safety().forEach(text -> items.add(new AdviceItem(AdviceCategory.SAFETY, truncate(text))));
        draft.nutritionTips().forEach(text -> items.add(new AdviceItem(AdviceCategory.NUTRITION_TIP, truncate(text))));

        return new Recommendation(activity.activityId(), activity.userId(),
                activity.type() != null ? activity.type() : "GENERAL_WORKOUT",
                activity.durationMinutes(), activity.caloriesBurned(),
                truncate(draft.summary(), 20_000), truncate(draft.dietGuidance(), 4000),
                truncate(draft.hydrationPlan(), 4000), draft.generatedBy(), grounded, items);
    }

    private static String truncate(String text) {
        return truncate(text, 1000);
    }

    /** Model output has no hard length limit; the columns do. */
    private static String truncate(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
