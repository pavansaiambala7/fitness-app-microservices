package com.fitness.activityservice.repository;

import com.fitness.activityservice.model.ActivityType;

import java.time.LocalDateTime;

/**
 * The natural key of a session: the same type starting at the same moment is the same
 * session. Backed by a unique constraint in the schema; also used as a {@code Set} element,
 * which a record supports out of the box through its generated equals/hashCode.
 */
public record ActivityKey(ActivityType type, LocalDateTime startTime) {
}
