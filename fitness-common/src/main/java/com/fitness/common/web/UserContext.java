package com.fitness.common.web;

import java.util.Objects;
import java.util.Set;

/**
 * The authenticated caller, as far as business code needs to know.
 *
 * <p>A record: immutable, with {@code equals}, {@code hashCode} and {@code toString} derived
 * from its components. Controllers and services depend on this instead of on Spring
 * Security's {@code Jwt}, so they can be unit-tested without building a token.
 *
 * @param userId    the token subject ({@code sub} claim) - the stable user id platform-wide
 * @param email     may be null for service accounts
 * @param firstName may be null
 * @param lastName  may be null
 * @param roles     realm roles without the {@code ROLE_} prefix, e.g. {@code USER}, {@code ADMIN}
 */
public record UserContext(String userId, String email, String firstName, String lastName, Set<String> roles) {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_SERVICE = "SERVICE";

    /** Compact canonical constructor: validates and defensively copies. */
    public UserContext {
        Objects.requireNonNull(userId, "userId");
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean isAdmin() {
        return hasRole(ROLE_ADMIN);
    }
}
