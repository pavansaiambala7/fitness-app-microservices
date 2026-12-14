package com.fitness.userservice.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Records every call to the annotated method in the audit log, successful or not.
 * Implemented by {@link AuditAspect}; the business method contains no audit code at all,
 * which is the point of AOP - a cross-cutting concern written once.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Auditable {

    /** Stable action name, e.g. {@code PROFILE_UPDATED}. */
    String value();
}
