package com.fitness.activityservice.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One logged training session.
 *
 * <h2>Enum columns on MySQL</h2>
 * Hibernate 6 maps {@code @Enumerated(STRING)} to a native MySQL {@code ENUM(...)} column
 * type. The migration declares plain {@code VARCHAR} - adding an enum constant should not need
 * an {@code ALTER TABLE} - so {@code @JdbcTypeCode(VARCHAR)} tells Hibernate what the column
 * really is; without it {@code ddl-auto=validate} refuses to start.
 *
 * <h2>Identifiers</h2>
 * A UUID generated in Java, not an {@code AUTO_INCREMENT}: Hibernate knows the id before the
 * INSERT, so the CSV import can send hundreds of rows as JDBC batches.
 */
@Entity
@Table(name = "activities")
@EntityListeners(AuditingEntityListener.class)
public class Activity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(length = 36)
    private String id;

    @Column(nullable = false, length = 64)
    private String userId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    private ActivityType type;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(nullable = false)
    private int caloriesBurned;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private CalorieMethod calorieMethod;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private Intensity intensity;

    private Integer stepsCount;
    private Integer averageHeartRate;
    private Double distanceKm;

    /** Wall-clock time of the session as the user experienced it - hence local, not an instant. */
    @Column(nullable = false)
    private LocalDateTime startTime;

    @Convert(converter = MetricsConverter.class)
    @Column(length = 4000)
    private Map<String, Object> additionalMetrics;

    /**
     * Sets belong to the session: they are saved with it ({@code cascade}) and a set removed
     * from this list is deleted ({@code orphanRemoval}). {@code @OrderBy} sorts in SQL.
     */
    @OneToMany(mappedBy = "activity", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("setNumber ASC")
    private List<ExerciseSet> sets = new ArrayList<>();

    @Version
    private Long version;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(nullable = false)
    private Instant updatedAt;

    protected Activity() {
    }

    public Activity(String userId, ActivityType type, int durationMinutes, LocalDateTime startTime) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.type = Objects.requireNonNull(type, "type");
        this.durationMinutes = durationMinutes;
        this.startTime = Objects.requireNonNull(startTime, "startTime");
    }

    /** Replaces every set. The old ones become orphans and are deleted at flush. */
    public void replaceSets(Collection<ExerciseSet> newSets) {
        sets.clear();
        newSets.forEach(this::addSet);
    }

    public void addSet(ExerciseSet set) {
        set.attachTo(this);
        sets.add(set);
    }

    /** Total volume load (sum of reps x weight), the standard measure of resistance-training work. */
    public double volumeLoadKg() {
        return sets.stream().mapToDouble(ExerciseSet::volumeKg).sum();
    }

    public void recordCalories(int calories, CalorieMethod method) {
        this.caloriesBurned = calories;
        this.calorieMethod = method;
    }

    // ------------------------------------------------------------------ accessors

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public ActivityType getType() {
        return type;
    }

    public void setType(ActivityType type) {
        this.type = type;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public void setDurationMinutes(int durationMinutes) {
        this.durationMinutes = durationMinutes;
    }

    public int getCaloriesBurned() {
        return caloriesBurned;
    }

    public CalorieMethod getCalorieMethod() {
        return calorieMethod;
    }

    public Intensity getIntensity() {
        return intensity;
    }

    public void setIntensity(Intensity intensity) {
        this.intensity = intensity;
    }

    public Integer getStepsCount() {
        return stepsCount;
    }

    public void setStepsCount(Integer stepsCount) {
        this.stepsCount = stepsCount;
    }

    public Integer getAverageHeartRate() {
        return averageHeartRate;
    }

    public void setAverageHeartRate(Integer averageHeartRate) {
        this.averageHeartRate = averageHeartRate;
    }

    public Double getDistanceKm() {
        return distanceKm;
    }

    public void setDistanceKm(Double distanceKm) {
        this.distanceKm = distanceKm;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public Map<String, Object> getAdditionalMetrics() {
        return additionalMetrics == null ? Map.of() : additionalMetrics;
    }

    public void setAdditionalMetrics(Map<String, Object> additionalMetrics) {
        this.additionalMetrics = additionalMetrics;
    }

    public List<ExerciseSet> getSets() {
        return Collections.unmodifiableList(sets);
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** Generated id: equal only when both ids are assigned; constant hash code (see ExerciseSet). */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof Activity that && id != null && id.equals(that.getId());
    }

    @Override
    public int hashCode() {
        return Activity.class.hashCode();
    }

    @Override
    public String toString() {
        return "Activity[id=" + id + ", type=" + type + ", startTime=" + startTime + "]";
    }
}
