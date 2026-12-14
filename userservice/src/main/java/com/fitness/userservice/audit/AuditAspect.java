package com.fitness.userservice.audit;

import com.fitness.common.web.RequestContext;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Implements {@link Auditable}.
 *
 * <h2>Ordering against {@code @Transactional}</h2>
 * Both this aspect and Spring's transaction interceptor wrap the same proxy. The
 * transaction advisor runs at {@code Ordered.LOWEST_PRECEDENCE} (innermost); this one is
 * given a higher precedence, so it is the <em>outer</em> layer:
 *
 * <pre>
 *   AuditAspect  ->  TransactionInterceptor  ->  UserService.updateProfile()
 * </pre>
 *
 * That means the audit outcome is decided after the transaction has committed or rolled
 * back. A failure that only appears at commit time - an optimistic-lock conflict detected
 * on flush - is therefore recorded as FAILURE, not as a SUCCESS that never happened.
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class AuditAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);

    private final AuditRecorder recorder;

    public AuditAspect(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    @Around("@annotation(auditable)")
    public Object audit(ProceedingJoinPoint joinPoint, Auditable auditable) throws Throwable {
        String userId = currentUserId();
        try {
            Object result = joinPoint.proceed();
            safeRecord(userId, auditable.value(), AuditEntry.Outcome.SUCCESS, null);
            return result;
        } catch (Throwable failure) {
            safeRecord(userId, auditable.value(), AuditEntry.Outcome.FAILURE,
                    failure.getClass().getSimpleName() + ": " + failure.getMessage());
            throw failure;
        }
    }

    /** Auditing must never turn a successful request into a failed one. */
    private void safeRecord(String userId, String action, AuditEntry.Outcome outcome, String detail) {
        try {
            recorder.record(userId, action, outcome, detail, MDC.get(RequestContext.MDC_REQUEST_ID));
        } catch (RuntimeException e) {
            log.error("Could not write audit entry {} {} for {}", action, outcome, userId, e);
        }
    }

    private static String currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null ? authentication.getName() : null;
    }
}
