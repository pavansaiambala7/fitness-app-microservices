package com.fitness.common.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects the authenticated caller into a controller method:
 *
 * <pre>{@code
 * @GetMapping("/me")
 * public UserResponse me(@CurrentUser UserContext user) { ... }
 * }</pre>
 *
 * Resolved by {@link CurrentUserArgumentResolver}. It replaces
 * {@code @RequestHeader("X-User-ID") String userId}, which trusted a header any client could
 * set: the identity now comes from the JWT this service validated itself.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface CurrentUser {
}
