package com.fitness.userservice.service;

import com.fitness.userservice.audit.AuditEntry;
import com.fitness.userservice.dto.Responses.AuditEntryResponse;
import com.fitness.userservice.dto.Responses.MeasurementResponse;
import com.fitness.userservice.dto.Responses.UserResponse;
import com.fitness.userservice.dto.Responses.UserSummary;
import com.fitness.userservice.model.BodyMeasurement;
import com.fitness.userservice.model.User;
import org.springframework.stereotype.Component;

/**
 * Entity -> DTO conversion in one place.
 *
 * <p>Entities never leave the service layer. Serialising one directly would expose every
 * column, couple the API to the schema, and - worst - trigger lazy loading during JSON
 * rendering, after the transaction has closed ({@code LazyInitializationException}). Mapping
 * inside the transaction to an immutable record avoids all three.
 */
@Component
public class UserMapper {

    private final NutritionCalculator nutritionCalculator;

    public UserMapper(NutritionCalculator nutritionCalculator) {
        this.nutritionCalculator = nutritionCalculator;
    }

    public UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getRole(),
                user.isProfileComplete(),
                user.getDateOfBirth(),
                nutritionCalculator.calculateAge(user.getDateOfBirth()),
                user.getGender(),
                user.getWeightKg(),
                user.getHeightCm(),
                user.getActivityLevel(),
                user.getFitnessGoal(),
                user.getDailyStepGoal(),
                nutritionCalculator.calculate(BodyMetrics.of(user)),
                user.getVersion() != null ? user.getVersion() : 0L,
                user.getCreatedAt(),
                user.getUpdatedAt());
    }

    public MeasurementResponse toResponse(BodyMeasurement measurement) {
        return new MeasurementResponse(measurement.getId(), measurement.getWeightKg(),
                measurement.getBodyFatPercent(), measurement.getWaistCm(), measurement.getMeasuredAt(),
                measurement.getNotes());
    }

    public UserSummary toSummary(User user, long measurementCount) {
        return new UserSummary(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                user.getFitnessGoal(), user.getActivityLevel(), measurementCount, user.getCreatedAt());
    }

    public AuditEntryResponse toResponse(AuditEntry entry) {
        return new AuditEntryResponse(entry.getId(), entry.getUserId(), entry.getAction(),
                entry.getOutcome().name(), entry.getDetail(), entry.getRequestId(), entry.getOccurredAt());
    }
}
