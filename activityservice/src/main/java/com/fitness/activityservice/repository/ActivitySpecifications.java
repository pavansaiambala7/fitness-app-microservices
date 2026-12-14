package com.fitness.activityservice.repository;

import com.fitness.activityservice.dto.ActivityFilter;
import com.fitness.activityservice.model.Activity;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the activity listing query from whichever filters the request supplied. The owner
 * filter is always present: it is what stops one user listing another's sessions.
 */
public final class ActivitySpecifications {

    private ActivitySpecifications() {
    }

    public static Specification<Activity> forUser(String userId, ActivityFilter filter) {
        List<Specification<Activity>> parts = new ArrayList<>();
        parts.add((root, query, cb) -> cb.equal(root.get("userId"), userId));
        if (filter.type() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("type"), filter.type()));
        }
        if (filter.intensity() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("intensity"), filter.intensity()));
        }
        if (filter.from() != null) {
            parts.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("startTime"), filter.from().atStartOfDay()));
        }
        if (filter.to() != null) {
            parts.add((root, query, cb) -> cb.lessThan(root.get("startTime"), filter.to().plusDays(1).atStartOfDay()));
        }
        return Specification.allOf(parts);
    }
}
