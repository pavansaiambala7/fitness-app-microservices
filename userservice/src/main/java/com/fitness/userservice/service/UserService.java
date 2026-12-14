package com.fitness.userservice.service;

import com.fitness.common.error.ResourceNotFoundException;
import com.fitness.common.logging.LogExecutionTime;
import com.fitness.common.web.ETags;
import com.fitness.common.web.PageResponse;
import com.fitness.userservice.audit.AuditEntryRepository;
import com.fitness.userservice.audit.Auditable;
import com.fitness.userservice.dto.MeasurementRequest;
import com.fitness.userservice.dto.Responses.AuditEntryResponse;
import com.fitness.userservice.dto.Responses.MeasurementResponse;
import com.fitness.userservice.dto.Responses.UserResponse;
import com.fitness.userservice.dto.Responses.UserSummary;
import com.fitness.userservice.dto.UpdateProfileRequest;
import com.fitness.userservice.dto.UserSearchCriteria;
import com.fitness.userservice.model.BodyMeasurement;
import com.fitness.userservice.model.User;
import com.fitness.userservice.repository.BodyMeasurementRepository;
import com.fitness.userservice.repository.UserMeasurementCount;
import com.fitness.userservice.repository.UserRepository;
import com.fitness.userservice.repository.UserSpecifications;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Profile and body-measurement use cases.
 *
 * <h2>Transactions</h2>
 * Read methods are {@code readOnly = true}: Hibernate then skips dirty checking at flush
 * (it does not snapshot loaded entities), and the JDBC driver may route to a replica.
 * Write methods use the default {@code REQUIRED} propagation and roll back on any
 * unchecked exception. Every method maps entities to records <em>before</em> returning,
 * while the persistence context is still open, because {@code open-in-view} is disabled.
 */
@Service
@LogExecutionTime
public class UserService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt");

    private final UserRepository users;
    private final BodyMeasurementRepository measurements;
    private final AuditEntryRepository auditEntries;
    private final UserMapper mapper;
    private final Clock clock;

    public UserService(UserRepository users, BodyMeasurementRepository measurements,
                       AuditEntryRepository auditEntries, UserMapper mapper, Clock clock) {
        this.users = users;
        this.measurements = measurements;
        this.auditEntries = auditEntries;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(String userId) {
        return mapper.toResponse(find(userId));
    }

    /**
     * Partial update guarded by optimistic locking at two levels:
     * <ol>
     *   <li>{@code If-Match} against the client's copy - catches an edit made from a stale
     *       form, however long ago it was loaded (412);</li>
     *   <li>{@code @Version} at flush - catches two transactions overlapping right now (409).</li>
     * </ol>
     */
    @Auditable("PROFILE_UPDATED")
    @Transactional
    public UserResponse updateProfile(String userId, UpdateProfileRequest request, String ifMatch) {
        User user = find(userId);
        ETags.checkIfMatch(ifMatch, user.getVersion(), "User " + userId);

        applyIfPresent(request.firstName(), user::setFirstName);
        applyIfPresent(request.lastName(), user::setLastName);
        applyIfPresent(request.dateOfBirth(), user::setDateOfBirth);
        applyIfPresent(request.gender(), user::setGender);
        applyIfPresent(request.heightCm(), user::setHeightCm);
        applyIfPresent(request.activityLevel(), user::setActivityLevel);
        applyIfPresent(request.fitnessGoal(), user::setFitnessGoal);
        applyIfPresent(request.dailyCalorieGoal(), user::setDailyCalorieGoal);
        applyIfPresent(request.dailyStepGoal(), user::setDailyStepGoal);

        if (request.weightKg() != null && !request.weightKg().equals(user.getWeightKg())) {
            // A weight edited on the profile is also a weigh-in, so the history stays complete.
            measurements.save(new BodyMeasurement(user, request.weightKg(), null, null, Instant.now(clock),
                    "Updated from profile"));
            user.updateCurrentWeight(request.weightKg());
        }

        // saveAndFlush, not save: the UPDATE must run now so the incremented @Version is in
        // the entity - and therefore in the ETag of this response.
        return mapper.toResponse(users.saveAndFlush(user));
    }

    @Auditable("MEASUREMENT_ADDED")
    @Transactional
    public MeasurementResponse addMeasurement(String userId, MeasurementRequest request) {
        User user = find(userId);
        Instant measuredAt = request.measuredAt() != null ? request.measuredAt() : Instant.now(clock);

        // Back-filled history must not overwrite the current weight with an older reading.
        boolean newest = measurements.findFirstByUser_IdOrderByMeasuredAtDesc(userId)
                .map(latest -> !measuredAt.isBefore(latest.getMeasuredAt()))
                .orElse(true);

        BodyMeasurement saved = measurements.save(new BodyMeasurement(user, request.weightKg(),
                request.bodyFatPercent(), request.waistCm(), measuredAt, request.notes()));
        if (newest) {
            // No save() call needed: the user is managed, so Hibernate's dirty checking
            // detects the change and issues the UPDATE when the transaction commits.
            user.updateCurrentWeight(request.weightKg());
        }
        return mapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<MeasurementResponse> getMeasurements(String userId, int page, int size) {
        if (!users.existsById(userId)) {
            throw new ResourceNotFoundException("User", userId);
        }
        Page<BodyMeasurement> result = measurements.findByUser_IdOrderByMeasuredAtDesc(userId, PageRequest.of(page, size));
        return PageResponse.from(result).map(mapper::toResponse);
    }

    /**
     * Admin search: one query for the page of users, one grouped query for all their
     * measurement counts, and the count query Spring Data runs for the total. Three
     * statements regardless of page size.
     */
    @Transactional(readOnly = true)
    public PageResponse<UserSummary> search(UserSearchCriteria criteria, int page, int size) {
        Page<User> result = users.findAll(UserSpecifications.matching(criteria), PageRequest.of(page, size, NEWEST_FIRST));
        List<String> ids = result.getContent().stream().map(User::getId).toList();

        Map<String, Long> counts = ids.isEmpty()
                ? Map.of()
                : measurements.countByUserIds(ids).stream()
                        .collect(Collectors.toMap(UserMeasurementCount::userId, UserMeasurementCount::count));

        return PageResponse.from(result).map(user -> mapper.toSummary(user, counts.getOrDefault(user.getId(), 0L)));
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditEntryResponse> auditTrail(String userId, int page, int size) {
        return PageResponse.from(auditEntries.findByUserIdOrderByOccurredAtDesc(userId, PageRequest.of(page, size)))
                .map(mapper::toResponse);
    }

    private User find(String userId) {
        return users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }

    /** A generic helper: works for any field type, thanks to the type parameter. */
    private static <T> void applyIfPresent(T value, Consumer<T> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }
}
