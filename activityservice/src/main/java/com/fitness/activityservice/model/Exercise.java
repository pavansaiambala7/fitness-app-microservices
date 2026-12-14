package com.fitness.activityservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An entry in the exercise catalogue, seeded by a Flyway migration and never modified by
 * the application.
 *
 * <p>{@link Immutable} tells Hibernate so: it skips dirty checking for these entities and
 * ignores any attempted update. {@code IDENTITY} ids are fine here - the catalogue is never
 * batch-inserted by the application, so the batching penalty does not apply.
 */
@Entity
@Table(name = "exercises")
@Immutable
public class Exercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    private MuscleGroup muscleGroup;

    @Column(nullable = false, length = 32)
    private String equipment;

    protected Exercise() {
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public MuscleGroup getMuscleGroup() {
        return muscleGroup;
    }

    public String getEquipment() {
        return equipment;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof Exercise that && id != null && id.equals(that.getId());
    }

    @Override
    public int hashCode() {
        return Exercise.class.hashCode();
    }
}
