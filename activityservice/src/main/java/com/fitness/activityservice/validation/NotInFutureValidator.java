package com.fitness.activityservice.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Implements {@link NotInFuture}. Null is valid; {@code @NotNull} expresses "required".
 *
 * <p>Session times are UTC wall-clock values throughout the platform (the dashboard sends
 * {@code toISOString()} without the zone, and the services run on a UTC clock), so "now" is
 * taken in UTC too - not in whatever zone the server happens to be configured for.
 */
public class NotInFutureValidator implements ConstraintValidator<NotInFuture, LocalDateTime> {

    private long toleranceMinutes;

    @Override
    public void initialize(NotInFuture annotation) {
        this.toleranceMinutes = annotation.toleranceMinutes();
    }

    @Override
    public boolean isValid(LocalDateTime value, ConstraintValidatorContext context) {
        return value == null || !value.isAfter(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(toleranceMinutes));
    }
}
