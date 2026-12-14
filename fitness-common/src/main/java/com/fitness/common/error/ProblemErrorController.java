package com.fitness.common.error;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The last net: the servlet container's {@code /error} dispatch.
 *
 * <p>Some failures reach neither a handler nor a filter - a malformed request line that
 * Tomcat rejects, a {@code response.sendError()} from a servlet component, an error while
 * the response was being written. The container forwards those to {@code /error}, where
 * Spring Boot's {@code BasicErrorController} would answer in its own JSON shape. Declaring an
 * {@link ErrorController} bean makes Boot back off, so all three layers (advice, filter,
 * container) produce the same problem body.
 *
 * <p>The request attributes read here ({@code jakarta.servlet.error.*}) are defined by the
 * Servlet specification; the container sets them before forwarding.
 */
@RestController
public class ProblemErrorController implements ErrorController {

    private static final Logger log = LoggerFactory.getLogger(ProblemErrorController.class);

    @RequestMapping(path = "${server.error.path:/error}", produces = MediaType.APPLICATION_PROBLEM_JSON_VALUE)
    public ResponseEntity<ProblemDetail> error(HttpServletRequest request) {
        HttpStatus status = resolveStatus(request);
        String path = stringAttribute(request, RequestDispatcher.ERROR_REQUEST_URI, request.getRequestURI());
        Object exception = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);

        ErrorCode code = exception instanceof Throwable throwable
                ? ExceptionClassifier.classify(throwable)
                : ErrorCode.fromStatus(status.value());
        if (code == ErrorCode.INTERNAL_ERROR && !status.is5xxServerError()) {
            code = ErrorCode.fromStatus(status.value());
        }

        if (status.is5xxServerError()) {
            log.error("Container-level error {} on {}", status.value(), path,
                    exception instanceof Throwable throwable ? throwable : null);
        }

        String detail = status == HttpStatus.NOT_FOUND
                ? "No endpoint matches " + path
                : stringAttribute(request, RequestDispatcher.ERROR_MESSAGE, status.getReasonPhrase());

        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(Problems.of(code, status, detail, path));
    }

    private static HttpStatus resolveStatus(HttpServletRequest request) {
        if (request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer code) {
            HttpStatus resolved = HttpStatus.resolve(code);
            if (resolved != null) {
                return resolved;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private static String stringAttribute(HttpServletRequest request, String name, String fallback) {
        return request.getAttribute(name) instanceof String text && !text.isBlank() ? text : fallback;
    }
}
