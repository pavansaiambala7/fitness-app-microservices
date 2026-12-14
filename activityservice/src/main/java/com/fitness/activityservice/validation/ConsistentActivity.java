package com.fitness.activityservice.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Cross-field rules for a session that no single-field annotation can express: a distance
 * only for activities that cover one, exercise sets only for strength-type activities, and
 * set numbers unique within the session.
 *
 * <p>Placed on the type rather than a field, so its validator receives the whole object.
 */
@Documented
@Constraint(validatedBy = ConsistentActivityValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ConsistentActivity {

    String message() default "Inconsistent activity";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
