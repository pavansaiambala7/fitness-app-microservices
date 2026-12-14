package com.fitness.userservice.validation;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class MinimumAgeValidatorTest {

    private static final Clock FIXED = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);

    private static jakarta.validation.ValidatorFactory factory;
    private static Validator validator;

    record Signup(@MinimumAge(13) LocalDate dateOfBirth) {
    }

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void close() {
        factory.close();
    }

    @Test
    @DisplayName("Exactly the minimum age on the day is valid; one day short is not")
    void boundary() {
        MinimumAgeValidator direct = new MinimumAgeValidator(FIXED);
        direct.initialize(new Signup(null).getClass().getRecordComponents()[0].getAnnotation(MinimumAge.class));

        assertThat(direct.isValid(LocalDate.of(2013, 6, 15), null)).isTrue();
        assertThat(direct.isValid(LocalDate.of(2013, 6, 16), null)).isFalse();
    }

    @Test
    @DisplayName("Null is valid - optionality is @NotNull's job")
    void nullIsValid() {
        assertThat(validator.validate(new Signup(null))).isEmpty();
    }

    @Test
    @DisplayName("The message is interpolated from ValidationMessages.properties")
    void messageInterpolation() {
        assertThat(validator.validate(new Signup(LocalDate.now().minusYears(5))))
                .singleElement()
                .satisfies(violation -> assertThat(violation.getMessage())
                        .isEqualTo("You must be at least 13 years old to use the platform"));
    }
}
