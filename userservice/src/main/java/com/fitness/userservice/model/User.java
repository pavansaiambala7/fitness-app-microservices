package com.fitness.userservice.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "users", indexes = {
        @Index(name = "idx_users_keycloak_id", columnList = "keycloakId", unique = true)
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(unique = true)
    private String keycloakId;

    /** BCrypt hash. Null for users provisioned through Keycloak, which owns their credentials. */
    private String password;

    private String firstName;
    private String lastName;

    // --- Body metrics used to derive BMR / TDEE / macro targets ---
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    private Gender gender;

    private Double weightKg;
    private Double heightCm;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ActivityLevel activityLevel = ActivityLevel.MODERATELY_ACTIVE;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private FitnessGoal fitnessGoal = FitnessGoal.MAINTENANCE;

    /**
     * Explicit override. When null the goal is computed from BMR/TDEE on read,
     * so the target tracks weight changes instead of going stale.
     */
    private Integer dailyCalorieGoal;

    private Integer dailyStepGoal;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private UserRole role = UserRole.USER;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}
