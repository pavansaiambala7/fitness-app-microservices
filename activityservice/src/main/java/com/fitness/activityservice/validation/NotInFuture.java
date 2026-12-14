package com.fitness.activityservice.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A {@code LocalDateTime} no later than now plus a small tolerance. The built-in
 * {@code @PastOrPresent} has no tolerance, so a client clock a few seconds ahead of the
 * server would fail perfectly honest requests.
 */
@Documented
@Constraint(validatedBy = NotInFutureValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface NotInFuture {

    long toleranceMinutes() default 5;

    String message() default "{fitness.activity.startTime.future}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
