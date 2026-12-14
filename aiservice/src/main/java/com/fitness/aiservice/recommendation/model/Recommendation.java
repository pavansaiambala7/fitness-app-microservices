package com.fitness.aiservice.recommendation.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A stored coaching recommendation for one activity.
 *
 * <p>Moved from MongoDB to PostgreSQL: the data is a fixed shape with one unique key, which a
 * relational table expresses directly, and the service already needs PostgreSQL for pgvector.
 *
 * <h2>{@code @ElementCollection}</h2>
 * The four advice lists are {@link AdviceItem} values in a child table, not entities: they have
 * no identity of their own and live and die with their recommendation. {@code @OrderColumn}
 * stores each item's position so the list comes back in the order it was written.
 *
 * <h2>{@code @BatchSize} - a third N+1 remedy</h2>
 * Listing ten recommendations would otherwise load each one's items with a separate query.
 * With {@code @BatchSize(size = 50)}, the first access loads the items of up to 50 loaded
 * recommendations in a single {@code WHERE recommendation_id IN (...)} query. (The user service
 * uses an entity graph, the activity service a fetch-join on a page of ids.)
 */
@Entity
@Table(name = "recommendations")
@EntityListeners(AuditingEntityListener.class)
public class Recommendation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(length = 36)
    private String id;

    /** Unique: a redelivered message cannot create a second recommendation. */
    @Column(nullable = false, unique = true, length = 36)
    private String activityId;

    @Column(nullable = false, length = 64)
    private String userId;

    @Column(nullable = false, length = 32)
    private String activityType;

    private int durationMinutes;
    private int caloriesBurned;

    @Column(nullable = false, length = 20000)
    private String summary;

    @Column(length = 4000)
    private String dietGuidance;

    @Column(length = 4000)
    private String hydrationPlan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private GeneratedBy generatedBy;

    /** False when no indexed passage cleared the relevance threshold. */
    private boolean ragGrounded;

    @ElementCollection
    @CollectionTable(name = "recommendation_items", joinColumns = @JoinColumn(name = "recommendation_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 50)
    private List<AdviceItem> items = new ArrayList<>();

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected Recommendation() {
    }

    public Recommendation(String activityId, String userId, String activityType, int durationMinutes,
                          int caloriesBurned, String summary, String dietGuidance, String hydrationPlan,
                          GeneratedBy generatedBy, boolean ragGrounded, List<AdviceItem> items) {
        this.activityId = Objects.requireNonNull(activityId, "activityId");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.activityType = activityType;
        this.durationMinutes = durationMinutes;
        this.caloriesBurned = caloriesBurned;
        this.summary = summary;
        this.dietGuidance = dietGuidance;
        this.hydrationPlan = hydrationPlan;
        this.generatedBy = generatedBy;
        this.ragGrounded = ragGrounded;
        this.items = new ArrayList<>(items);
    }

    public String getId() {
        return id;
    }

    public String getActivityId() {
        return activityId;
    }

    public String getUserId() {
        return userId;
    }

    public String getActivityType() {
        return activityType;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public int getCaloriesBurned() {
        return caloriesBurned;
    }

    public String getSummary() {
        return summary;
    }

    public String getDietGuidance() {
        return dietGuidance;
    }

    public String getHydrationPlan() {
        return hydrationPlan;
    }

    public GeneratedBy getGeneratedBy() {
        return generatedBy;
    }

    public boolean isRagGrounded() {
        return ragGrounded;
    }

    public List<AdviceItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof Recommendation that && id != null && id.equals(that.getId());
    }

    @Override
    public int hashCode() {
        return Recommendation.class.hashCode();
    }
}
