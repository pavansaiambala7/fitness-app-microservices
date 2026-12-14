package com.fitness.common.logging;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.time.Duration;

/**
 * Logs how long {@link LogExecutionTime} methods take, at WARN when they are slow.
 *
 * <h2>How Spring AOP applies this</h2>
 * Spring does not modify the annotated class. At startup it wraps the bean in a
 * <em>proxy</em> (a CGLIB subclass) and hands the proxy to everyone who injects the bean.
 * A call goes caller -> proxy -> this advice -> real method.
 *
 * <p>The consequence every Spring developer meets eventually: a call from one method of a
 * bean to another method of the <em>same</em> bean ({@code this.other()}) never passes
 * through the proxy, so it is not timed - and, by the same mechanism, not
 * {@code @Transactional}, not {@code @Async}, not {@code @PreAuthorize} either.
 *
 * <h2>The pointcut</h2>
 * {@code @annotation(..)} matches methods carrying the annotation; {@code @within(..)}
 * matches every method of a class carrying it.
 */
@Aspect
public class ExecutionTimeAspect {

    private final Duration defaultThreshold;

    public ExecutionTimeAspect(Duration defaultThreshold) {
        this.defaultThreshold = defaultThreshold;
    }

    @Around("@annotation(com.fitness.common.logging.LogExecutionTime) "
            + "|| @within(com.fitness.common.logging.LogExecutionTime)")
    public Object time(ProceedingJoinPoint joinPoint) throws Throwable {
        long start = System.nanoTime();
        boolean failed = false;
        try {
            return joinPoint.proceed();
        } catch (Throwable t) {
            failed = true;
            throw t; // timing must never change behaviour: rethrow exactly what was thrown
        } finally {
            report(joinPoint, Duration.ofNanos(System.nanoTime() - start), failed);
        }
    }

    private void report(ProceedingJoinPoint joinPoint, Duration elapsed, boolean failed) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Class<?> target = signature.getDeclaringType();
        // Log under the target class's logger so the output can be filtered per class.
        Logger log = LoggerFactory.getLogger(target);
        String method = target.getSimpleName() + "." + signature.getName();
        long millis = elapsed.toMillis();
        String outcome = failed ? "failed" : "completed";

        if (millis >= thresholdFor(signature, target)) {
            log.warn("Slow call: {} {} in {} ms", method, outcome, millis);
        } else if (log.isDebugEnabled()) {
            log.debug("{} {} in {} ms", method, outcome, millis);
        }
    }

    private long thresholdFor(MethodSignature signature, Class<?> target) {
        LogExecutionTime annotation = AnnotatedElementUtils.findMergedAnnotation(signature.getMethod(),
                LogExecutionTime.class);
        if (annotation == null) {
            annotation = AnnotatedElementUtils.findMergedAnnotation(target, LogExecutionTime.class);
        }
        return annotation != null && annotation.thresholdMillis() >= 0
                ? annotation.thresholdMillis()
                : defaultThreshold.toMillis();
    }
}
