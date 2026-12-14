package com.fitness.userservice.repository;

import com.fitness.userservice.dto.UserSearchCriteria;
import com.fitness.userservice.model.User;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds the admin user search out of composable predicates.
 *
 * <p>A {@link Specification} is a function from (root, query, criteria builder) to a JPA
 * {@code Predicate}. Each filter is one small specification; the search combines whichever
 * filters the request actually supplied. The alternative - a derived query method for every
 * combination of three optional filters - would need eight methods.
 *
 * <p>The Criteria API builds the query from objects, so user input is always a bound
 * parameter and can never be concatenated into SQL.
 */
public final class UserSpecifications {

    private UserSpecifications() {
    }

    public static Specification<User> matching(UserSearchCriteria criteria) {
        List<Specification<User>> filters = new ArrayList<>();
        if (criteria.goal() != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("fitnessGoal"), criteria.goal()));
        }
        if (criteria.activityLevel() != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("activityLevel"), criteria.activityLevel()));
        }
        if (criteria.q() != null && !criteria.q().isBlank()) {
            filters.add(nameOrEmailContains(criteria.q()));
        }
        return Specification.allOf(filters);
    }

    static Specification<User> nameOrEmailContains(String text) {
        String pattern = "%" + escapeLike(text.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("email")), pattern, '\\'),
                cb.like(cb.lower(root.get("firstName")), pattern, '\\'),
                cb.like(cb.lower(root.get("lastName")), pattern, '\\'));
    }

    /** '%' and '_' are LIKE wildcards; a search for "100%" must match them literally. */
    static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
