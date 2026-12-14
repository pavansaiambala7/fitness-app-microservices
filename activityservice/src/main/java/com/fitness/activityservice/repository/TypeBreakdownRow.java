package com.fitness.activityservice.repository;

import com.fitness.activityservice.model.ActivityType;

/** Projection for {@link ActivityRepository#breakdownByType}. */
public record TypeBreakdownRow(ActivityType type, Long sessions, Long calories, Long minutes) {
}
