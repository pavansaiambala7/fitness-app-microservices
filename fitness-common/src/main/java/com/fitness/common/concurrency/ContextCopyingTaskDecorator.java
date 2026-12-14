package com.fitness.common.concurrency;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Map;

/**
 * Carries the caller's thread-local context onto a pool thread.
 *
 * <p>The MDC (correlation id) and Spring Security's {@code SecurityContextHolder} are both
 * {@code ThreadLocal}s. Work handed to an executor runs on a <em>different</em> thread, which
 * sees neither: its log lines lose the request id and any security check on it sees an
 * anonymous user. A {@link TaskDecorator} wraps each task at submission time - still on the
 * caller's thread - so it can capture the context there and install it on the worker.
 *
 * <p>The worker's previous state is restored in {@code finally}. Pool threads are reused;
 * leaving one request's identity on a thread would hand it to the next, unrelated task.
 */
public class ContextCopyingTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable task) {
        // Captured on the submitting thread.
        Map<String, String> callerMdc = MDC.getCopyOfContextMap();
        SecurityContext callerSecurity = SecurityContextHolder.getContext();

        return () -> {
            // Runs on the pool thread.
            Map<String, String> previousMdc = MDC.getCopyOfContextMap();
            SecurityContext previousSecurity = SecurityContextHolder.getContext();
            try {
                setMdc(callerMdc);
                SecurityContextHolder.setContext(callerSecurity);
                task.run();
            } finally {
                setMdc(previousMdc);
                SecurityContextHolder.setContext(previousSecurity);
            }
        };
    }

    private static void setMdc(Map<String, String> context) {
        if (context == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }
}
