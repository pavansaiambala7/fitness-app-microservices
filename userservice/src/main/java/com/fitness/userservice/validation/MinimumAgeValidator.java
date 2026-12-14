package com.fitness.userservice.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Validates {@link MinimumAge}.
 *
 * <p>Null is <em>valid</em>: by Bean Validation convention every constraint except
 * {@code @NotNull} ignores null, so "optional but, if present, at least 13 years ago" is
 * just {@code @MinimumAge(13)}, and "required" is expressed separately with {@code @NotNull}.
 *
 * <p>Spring creates validators through its bean factory, so a validator could have
 * dependencies injected; this one only needs a clock.
 */
public class MinimumAgeValidator implements ConstraintValidator<MinimumAge, LocalDate> {

    private final Clock clock;
    private int minimumYears;

    public MinimumAgeValidator() {
        this(Clock.systemDefaultZone());
    }

    MinimumAgeValidator(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void initialize(MinimumAge annotation) {
        this.minimumYears = annotation.value();
    }

    @Override
    public boolean isValid(LocalDate dateOfBirth, ConstraintValidatorContext context) {
        if (dateOfBirth == null) {
            return true;
        }
        LocalDate latestAllowed = LocalDate.now(clock).minusYears(minimumYears);
        return !dateOfBirth.isAfter(latestAllowed);
    }
}
