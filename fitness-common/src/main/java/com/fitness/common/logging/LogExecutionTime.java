package com.fitness.common.logging;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Times a method, or every public method of a class, and logs slow calls.
 *
 * <p>The annotation itself does nothing; {@link ExecutionTimeAspect} finds it at runtime.
 * That is why it needs {@code RetentionPolicy.RUNTIME} - with the default
 * {@code CLASS} retention the annotation is compiled into the bytecode but invisible to
 * reflection, and the aspect would never match.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface LogExecutionTime {

    /** Override the global threshold for this method, in milliseconds. Negative means "use the default". */
    long thresholdMillis() default -1;
}
