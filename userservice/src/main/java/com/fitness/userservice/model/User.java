package com.fitness.userservice.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A platform user and their body-metric profile.
 *
 * <h2>Identity</h2>
 * The primary key is a UUID assigned at registration, and it becomes the {@code sub} claim of
 * every token this user is issued - so it is the user id in every service. Email is the login
 * name; the password is stored only as a BCrypt hash.
 *
 * <p>An assigned id raises a JPA subtlety: Spring Data decides between {@code persist} and
 * {@code merge} by asking whether the entity is new, and with an assigned id it cannot
 * infer that from the id. It falls back to the {@link Version} attribute: a {@code null}
 * {@code Long} version means "never saved". That is why the version is a wrapper type.
 *
 * <h2>Why no Lombok</h2>
 * {@code @Data} on an entity generates {@code equals}/{@code hashCode} over every field,
 * including the lazy {@code measurements} collection - touching it outside a session throws,
 * and any mutable field in a hash code breaks the entity once it sits in a {@code HashSet}.
 * The methods below are written by hand and depend on the id only.
 */
@Entity
@Table(name = "users")
@EntityListeners(AuditingEntityListener.class)
public class User {

    @Id
    @Column(length = 64)
    private String id;

    @Column(nullable = false, unique = true)
    private String email;

    /**
     * BCrypt hash, never the password. BCrypt salts each hash and is deliberately slow (2^12
     * rounds here), so a leaked table cannot be reversed with precomputed tables and is
     * expensive to brute-force. Never serialised: no DTO has a field for it.
     */
    @Column(length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UserRole role = UserRole.USER;

    private String firstName;
    private String lastName;

    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Gender gender;

    /** Latest weight; the full history lives in {@link #measurements}. */
    private Double weightKg;
    private Double heightCm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ActivityLevel activityLevel = ActivityLevel.MODERATELY_ACTIVE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private FitnessGoal fitnessGoal = FitnessGoal.MAINTENANCE;

    /** Explicit override. Null means "compute from BMR/TDEE", so it tracks weight changes. */
    private Integer dailyCalorieGoal;
    private Integer dailyStepGoal;

    /**
     * One-to-many, owned by {@link BodyMeasurement#getUser()} ({@code mappedBy}): the foreign
     * key lives in the child table, so the child side writes it.
     *
     * <ul>
     *   <li>{@code LAZY} (the default for collections) - loading a user does not load years
     *       of measurements. Queries that need them fetch them explicitly.</li>
     *   <li>{@code cascade = ALL} - saving the user saves new measurements with it.</li>
     *   <li>{@code orphanRemoval} - removing a measurement from this list deletes its row.</li>
     * </ul>
     */
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("measuredAt DESC")
    private List<BodyMeasurement> measurements = new ArrayList<>();

    /**
     * Optimistic locking. Hibernate adds {@code WHERE version = ?} to every UPDATE and bumps
     * the value; if another transaction got there first the UPDATE matches no row and the
     * flush fails with an {@code OptimisticLockException} instead of silently overwriting.
     */
    @Version
    private Long version;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(nullable = false)
    private Instant updatedAt;

    /** For JPA, which instantiates entities reflectively. Not for application code. */
    protected User() {
    }

    public User(String id, String email, String passwordHash, String firstName, String lastName) {
        this.id = Objects.requireNonNull(id, "id");
        this.email = Objects.requireNonNull(email, "email");
        this.passwordHash = passwordHash;
        this.firstName = firstName;
        this.lastName = lastName;
    }

    /**
     * The fields every calorie and macro calculation needs. Until they are filled in, the
     * dashboard prompts for them and estimates fall back to a reference adult.
     */
    public boolean isProfileComplete() {
        return dateOfBirth != null && gender != null && weightKg != null && heightCm != null;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserRole getRole() {
        return role;
    }

    public void promoteTo(UserRole newRole) {
        this.role = Objects.requireNonNull(newRole, "role");
    }

    /**
     * Sets the current weight. New weigh-ins are saved through their own repository rather
     * than by adding to {@link #measurements}: appending to a lazy collection forces
     * Hibernate to load the entire collection first, i.e. every weigh-in the user ever made,
     * just to add one row. The collection is kept for reads, where it is fetched on purpose.
     */
    public void updateCurrentWeight(double weightKg) {
        this.weightKg = weightKg;
    }

    // ------------------------------------------------------------------ accessors

    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender gender) {
        this.gender = gender;
    }

    public Double getWeightKg() {
        return weightKg;
    }

    public Double getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(Double heightCm) {
        this.heightCm = heightCm;
    }

    public ActivityLevel getActivityLevel() {
        return activityLevel;
    }

    public void setActivityLevel(ActivityLevel activityLevel) {
        this.activityLevel = activityLevel;
    }

    public FitnessGoal getFitnessGoal() {
        return fitnessGoal;
    }

    public void setFitnessGoal(FitnessGoal fitnessGoal) {
        this.fitnessGoal = fitnessGoal;
    }

    public Integer getDailyCalorieGoal() {
        return dailyCalorieGoal;
    }

    public void setDailyCalorieGoal(Integer dailyCalorieGoal) {
        this.dailyCalorieGoal = dailyCalorieGoal;
    }

    public Integer getDailyStepGoal() {
        return dailyStepGoal;
    }

    public void setDailyStepGoal(Integer dailyStepGoal) {
        this.dailyStepGoal = dailyStepGoal;
    }

    /** Read-only view; only initialised when a query fetched it (see UserRepository). */
    public List<BodyMeasurement> getMeasurements() {
        return Collections.unmodifiableList(measurements);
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

    // --------------------------------------------------------- equality by identity

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        // getClass() comparison would break on Hibernate proxies (a runtime subclass);
        // instanceof accepts them.
        return other instanceof User that && id != null && id.equals(that.getId());
    }

    @Override
    public int hashCode() {
        // The id is assigned before persist and never changes, so it is safe in a hash code.
        return Objects.hashCode(id);
    }

    @Override
    public String toString() {
        // Deliberately excludes the lazy collection and personal data.
        return "User[id=" + id + ", version=" + version + "]";
    }
}
