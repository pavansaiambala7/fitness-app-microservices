package com.fitness.common.error;

import com.fitness.common.web.RequestContext;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

import java.net.URI;
import java.time.Instant;
import java.util.Map;

/**
 * Builds RFC 7807 {@link ProblemDetail} bodies - the single error shape every service and
 * the gateway return.
 *
 * <p>Spring 6 ships {@code ProblemDetail} natively and its own exception handlers already
 * produce one for framework errors (404, 405, 415...). Using the standard type instead of
 * the hand-rolled {@code ApiError} this project used to have means generic HTTP tooling
 * understands our errors, and the {@code application/problem+json} media type tells a
 * client what it is looking at.
 *
 * <pre>{@code
 * {
 *   "type": "https://fitness.local/problems/resource-not-found",
 *   "title": "Resource not found",
 *   "status": 404,
 *   "detail": "Activity not found: 42",
 *   "instance": "/api/activities/42",
 *   "errorCode": "RESOURCE_NOT_FOUND",
 *   "requestId": "4f1c...",
 *   "timestamp": "2026-11-22T10:15:30Z"
 * }
 * }</pre>
 */
public final class Problems {

    /** Shown in place of the real message for every 5xx - those can carry hostnames and SQL. */
    public static final String OPAQUE_SERVER_ERROR = "An unexpected error occurred.";

    private Problems() {
    }

    public static ProblemDetail of(ErrorCode code, String detail, String path) {
        return of(code, code.status(), detail, path);
    }

    public static ProblemDetail of(ErrorCode code, HttpStatusCode status, String detail, String path) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setType(code.type());
        problem.setTitle(code.title());
        problem.setDetail(status.is5xxServerError() ? OPAQUE_SERVER_ERROR : detail);
        if (path != null) {
            problem.setInstance(URI.create(path));
        }
        return decorate(problem, code);
    }

    /**
     * Adds the platform's standard extension properties to a problem that Spring built.
     * The framework sets status, title and detail; this adds what makes the error
     * traceable: a machine-readable code, the time, and the correlation id that also
     * appears on every log line for the request.
     */
    public static ProblemDetail decorate(ProblemDetail problem, ErrorCode code) {
        if (problem.getType() == null || "about:blank".equals(problem.getType().toString())) {
            problem.setType(code.type());
        }
        problem.setProperty("errorCode", code.name());
        problem.setProperty("timestamp", Instant.now().toString());
        String requestId = MDC.get(RequestContext.MDC_REQUEST_ID);
        if (requestId != null) {
            problem.setProperty("requestId", requestId);
        }
        return problem;
    }

    public static ProblemDetail withProperties(ProblemDetail problem, Map<String, Object> properties) {
        properties.forEach(problem::setProperty);
        return problem;
    }
}
