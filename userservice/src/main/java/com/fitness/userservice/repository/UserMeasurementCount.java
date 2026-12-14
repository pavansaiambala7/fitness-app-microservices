package com.fitness.userservice.repository;

/** Projection row for {@link BodyMeasurementRepository#countByUserIds}. */
public record UserMeasurementCount(String userId, long count) {
}
