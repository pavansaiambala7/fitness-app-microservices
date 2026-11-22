package com.fitness.activityservice.exception;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * The last net: the container-level {@code /error} dispatch.
 *
 * <p>Some failures never reach a handler <em>or</em> a filter, so neither
 * {@code @RestControllerAdvice} nor {@link ErrorHandlingFilter} sees them - a
 * malformed request line rejected by Tomcat, a {@code sendError()} from a
 * servlet component, an error raised while the response was being written. The
 * container forwards those to {@code /error}, where Spring Boot's
 * {@code BasicErrorController} would answer in its own shape.
 *
 * <p>Defining an {@link ErrorController} bean backs that auto-configuration off,
 * so every path out of this service - handler, filter or container - produces the
 * same {@link ApiError} body.
 */
@RestController
@Slf4j
public class ApiErrorController implements ErrorController {

    @RequestMapping("${server.error.path:${error.path:/error}}")
    public ResponseEntity<ApiError> handleError(HttpServletRequest request) {
        HttpStatus status = resolveStatus(request);
        String path = attribute(request, RequestDispatcher.ERROR_REQUEST_URI, request.getRequestURI());

        if (status.is5xxServerError()) {
            Object exception = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
            log.error("Container-level error {} on {}", status.value(), path,
                    exception instanceof Throwable throwable ? throwable : null);
        }

        ApiError body = ApiError.builder()
                .timestamp(Instant.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(messageFor(status, request))
                .path(path)
                .build();

        return ResponseEntity.status(status).body(body);
    }

    private HttpStatus resolveStatus(HttpServletRequest request) {
        Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        if (code instanceof Integer statusCode) {
            HttpStatus resolved = HttpStatus.resolve(statusCode);
            if (resolved != null) {
                return resolved;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private String messageFor(HttpStatus status, HttpServletRequest request) {
        if (status.is5xxServerError()) {
            // Never surface ERROR_MESSAGE for a 5xx: it carries the raw exception text.
            return "An unexpected error occurred";
        }
        if (status == HttpStatus.NOT_FOUND) {
            return "No endpoint matched " + attribute(request, RequestDispatcher.ERROR_REQUEST_URI, "this path");
        }
        String message = attribute(request, RequestDispatcher.ERROR_MESSAGE, null);
        return message != null && !message.isBlank() ? message : status.getReasonPhrase();
    }

    private String attribute(HttpServletRequest request, String name, String fallback) {
        Object value = request.getAttribute(name);
        return value instanceof String text && !text.isBlank() ? text : fallback;
    }
}
