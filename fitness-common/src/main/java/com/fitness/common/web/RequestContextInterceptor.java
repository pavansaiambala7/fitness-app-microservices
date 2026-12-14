package com.fitness.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.lang.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Duration;

/**
 * Per-request bookkeeping that needs to know <em>which handler</em> runs.
 *
 * <h2>Filter or interceptor?</h2>
 * A servlet filter wraps the whole request but runs before the {@code DispatcherServlet} has
 * chosen a handler, so it cannot know the controller method. A {@link HandlerInterceptor} is
 * invoked by the DispatcherServlet itself, after handler mapping:
 *
 * <pre>
 *   Filter chain  (correlation id, error net, Spring Security)
 *     -> DispatcherServlet
 *          -> HandlerMapping picks UserController#getMe
 *          -> preHandle()            <- here: handler known, user authenticated
 *          -> controller method (through any AOP proxies)
 *          -> postHandle()           (skipped when the handler throws)
 *          -> afterCompletion()      <- always runs, like a finally block
 * </pre>
 *
 * By the time {@code preHandle} runs Spring Security's filters have authenticated the
 * request, so this is also the right place to put the user id into the MDC.
 */
public class RequestContextInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RequestContextInterceptor.class);
    private static final String START_ATTRIBUTE = RequestContextInterceptor.class.getName() + ".start";

    private final Duration slowRequestThreshold;

    public RequestContextInterceptor(Duration slowRequestThreshold) {
        this.slowRequestThreshold = slowRequestThreshold;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START_ATTRIBUTE, System.nanoTime());
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()) {
            MDC.put(RequestContext.MDC_USER_ID, authentication.getName());
        }
        return true; // false would short-circuit: the handler would never run.
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, @Nullable Exception ex) {
        try {
            if (request.getAttribute(START_ATTRIBUTE) instanceof Long start) {
                long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
                String target = describe(handler);
                if (millis >= slowRequestThreshold.toMillis()) {
                    log.warn("Slow request: {} {} -> {} via {} took {} ms",
                            request.getMethod(), request.getRequestURI(), response.getStatus(), target, millis);
                } else if (log.isDebugEnabled()) {
                    log.debug("{} {} -> {} via {} in {} ms",
                            request.getMethod(), request.getRequestURI(), response.getStatus(), target, millis);
                }
            }
        } finally {
            MDC.remove(RequestContext.MDC_USER_ID);
        }
    }

    private static String describe(Object handler) {
        if (handler instanceof HandlerMethod method) {
            return method.getBeanType().getSimpleName() + "#" + method.getMethod().getName();
        }
        return handler.getClass().getSimpleName();
    }
}
