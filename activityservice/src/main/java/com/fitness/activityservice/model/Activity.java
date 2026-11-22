package com.fitness.activityservice.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name = "activities", indexes = {
        @Index(name = "idx_activities_user_start", columnList = "userId,startTime")
})
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Activity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ActivityType type;

    /** Minutes. */
    @Column(nullable = false)
    private Integer duration;

    @Column(nullable = false)
    private Integer caloriesBurned;

    /** True when caloriesBurned was estimated from MET rather than supplied by the client. */
    @Builder.Default
    private boolean caloriesEstimated = false;

    private Integer stepsCount;

    private Integer averageHeartRate;

    private Double distanceKm;

    @Enumerated(EnumType.STRING)
    private Intensity intensity;

    @Column(nullable = false)
    private LocalDateTime startTime;

    @Convert(converter = MetricsConverter.class)
    @Column(columnDefinition = "TEXT")
    private Map<String, Object> additionalMetrics;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}
