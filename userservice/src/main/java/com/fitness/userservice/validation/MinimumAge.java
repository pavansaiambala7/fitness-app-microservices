package com.fitness.userservice.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A date of birth that makes the person at least {@link #value()} years old today.
 *
 * <p>A custom Bean Validation constraint is two pieces: this annotation, meta-annotated with
 * {@link Constraint} to name its validator, and the {@link MinimumAgeValidator} that holds the
 * logic. The {@code message}, {@code groups} and {@code payload} attributes are required by
 * the specification. The message is a key resolved from {@code ValidationMessages.properties};
 * {@code {value}} inside it is replaced with this annotation's attribute.
 */
@Documented
@Constraint(validatedBy = MinimumAgeValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MinimumAge {

    int value();

    String message() default "{fitness.user.dateOfBirth.minimumAge}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
