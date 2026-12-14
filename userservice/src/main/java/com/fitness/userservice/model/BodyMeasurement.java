package com.fitness.userservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * One weigh-in. The owning side of the {@code User -> measurements} association.
 *
 * <h2>Why a sequence, not IDENTITY</h2>
 * With {@code IDENTITY} the database assigns the id during the INSERT, so Hibernate must
 * execute each INSERT immediately to learn it - which disables JDBC batching. A sequence
 * with {@code allocationSize = 50} lets Hibernate reserve 50 ids with one round trip and
 * batch the inserts. The database sequence must use the same increment.
 */
@Entity
@Table(name = "body_measurements")
public class BodyMeasurement {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "body_measurement_ids")
    @SequenceGenerator(name = "body_measurement_ids", sequenceName = "body_measurements_seq", allocationSize = 50)
    private Long id;

    /**
     * {@code @ManyToOne} defaults to EAGER, which would join the user into every measurement
     * query. LAZY gives a proxy that loads only if touched.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private Double weightKg;

    private Double bodyFatPercent;
    private Double waistCm;

    @Column(nullable = false)
    private Instant measuredAt;

    @Column(length = 500)
    private String notes;

    protected BodyMeasurement() {
    }

    public BodyMeasurement(User user, double weightKg, Double bodyFatPercent, Double waistCm,
                           Instant measuredAt, String notes) {
        this.user = Objects.requireNonNull(user, "user");
        this.weightKg = weightKg;
        this.bodyFatPercent = bodyFatPercent;
        this.waistCm = waistCm;
        this.measuredAt = Objects.requireNonNull(measuredAt, "measuredAt");
        this.notes = notes;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public Double getWeightKg() {
        return weightKg;
    }

    public Double getBodyFatPercent() {
        return bodyFatPercent;
    }

    public Double getWaistCm() {
        return waistCm;
    }

    public Instant getMeasuredAt() {
        return measuredAt;
    }

    public String getNotes() {
        return notes;
    }

    /**
     * Generated ids are null until persist, so equality by id alone would make two new
     * measurements equal. The usual answer: equal only if both have the same non-null id,
     * and a constant hash code so the hash does not change when the id is assigned.
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof BodyMeasurement that && id != null && id.equals(that.getId());
    }

    @Override
    public int hashCode() {
        return BodyMeasurement.class.hashCode();
    }

    @Override
    public String toString() {
        return "BodyMeasurement[id=" + id + ", measuredAt=" + measuredAt + "]";
    }
}
