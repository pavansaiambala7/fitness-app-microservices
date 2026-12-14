package com.fitness.activityservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.Objects;

/**
 * One set of one exercise within a session: "set 2: 8 reps of back squat at 100 kg".
 *
 * <p>Two {@code @ManyToOne} associations, both LAZY. The JPA default for {@code @ManyToOne}
 * is EAGER, which would make every query that loads sets also join the activity and the
 * exercise whether or not they are used - and, when loaded one by one, issue a query per set.
 */
@Entity
@Table(name = "exercise_sets")
public class ExerciseSet {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(length = 36)
    private String id;

    /** The owning side of Activity.sets: this column is the foreign key. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "activity_id", nullable = false)
    private Activity activity;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_id", nullable = false)
    private Exercise exercise;

    @Column(nullable = false)
    private int setNumber;

    @Column(nullable = false)
    private int reps;

    /** Null for bodyweight exercises. */
    private Double weightKg;

    /** Rate of perceived exertion, 1-10. */
    private Double rpe;

    protected ExerciseSet() {
    }

    public ExerciseSet(Exercise exercise, int setNumber, int reps, Double weightKg, Double rpe) {
        this.exercise = Objects.requireNonNull(exercise, "exercise");
        this.setNumber = setNumber;
        this.reps = reps;
        this.weightKg = weightKg;
        this.rpe = rpe;
    }

    /** Package-private: only {@link Activity#addSet} sets the back-reference, keeping both sides in sync. */
    void attachTo(Activity owner) {
        this.activity = owner;
    }

    public double volumeKg() {
        return weightKg == null ? 0.0 : reps * weightKg;
    }

    public String getId() {
        return id;
    }

    public Activity getActivity() {
        return activity;
    }

    public Exercise getExercise() {
        return exercise;
    }

    public int getSetNumber() {
        return setNumber;
    }

    public int getReps() {
        return reps;
    }

    public Double getWeightKg() {
        return weightKg;
    }

    public Double getRpe() {
        return rpe;
    }

    /**
     * The id is generated at persist, so it is null for a new set. Equality therefore needs a
     * non-null id on both sides, and the hash code is a per-class constant so it does not
     * change when the id is assigned - an entity whose hash code changes while it sits in a
     * {@code HashSet} becomes impossible to find or remove.
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof ExerciseSet that && id != null && id.equals(that.getId());
    }

    @Override
    public int hashCode() {
        return ExerciseSet.class.hashCode();
    }
}
