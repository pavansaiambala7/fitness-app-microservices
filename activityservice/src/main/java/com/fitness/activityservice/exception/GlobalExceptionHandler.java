package com.fitness.activityservice.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Handler-level exception handling for this service.
 *
 * <p>Extends {@link ResponseEntityExceptionHandler} so the framework's own typed
 * handlers keep their correct status codes. A catch-all
 * {@code @ExceptionHandler(Exception.class)} on a bare advice wins the resolver's
 * match over {@code DefaultHandlerExceptionResolver}, which turns 404, 405 and
 * 415 into 500. The base class declares more specific handlers for all of them.
 *
 * <p>Covers only what reaches the DispatcherServlet. Earlier failures are caught
 * by {@link ErrorHandlingFilter}; anything that reaches neither is rendered by
 * {@link ApiErrorController}.
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // ---------------------------------------------------------------- domain

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Object> handleNotFound(ResourceNotFoundException ex, WebRequest request) {
        return apiError(HttpStatus.NOT_FOUND, ex.getMessage(), request, null);
    }

    @ExceptionHandler(DuplicateActivityException.class)
    public ResponseEntity<Object> handleDuplicate(DuplicateActivityException ex, WebRequest request) {
        return apiError(HttpStatus.CONFLICT, ex.getMessage(), request, null);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Object> handleIllegalArgument(IllegalArgumentException ex, WebRequest request) {
        return apiError(HttpStatus.BAD_REQUEST, ex.getMessage(), request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrity(DataIntegrityViolationException ex, WebRequest request) {
        log.warn("Data integrity violation on {}: {}", path(request), ex.getMostSpecificCause().getMessage());
        return apiError(HttpStatus.CONFLICT, "The request conflicts with existing data", request, null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        log.error("Unhandled exception on {}", path(request), ex);
        return apiError(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", request, null);
    }

    // ----------------------------------------------------------- framework

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {

        Map<String, String> fieldErrors = new HashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> fieldErrors.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
        ex.getBindingResult().getGlobalErrors()
                .forEach(ge -> fieldErrors.putIfAbsent(ge.getObjectName(), ge.getDefaultMessage()));

        return apiError(HttpStatus.BAD_REQUEST, "Request validation failed", request, fieldErrors);
    }

    /**
     * Every endpoint here requires the {@code X-User-ID} the gateway stamps on the
     * request, so naming the missing header is the difference between a usable
     * error and a puzzle.
     */
    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(
            ServletRequestBindingException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {

        String message = ex instanceof MissingRequestHeaderException missing
                ? "Missing required header: " + missing.getHeaderName()
                : ex.getMessage();
        return apiError(HttpStatus.BAD_REQUEST, message, request, null);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {

        HttpStatus status = HttpStatus.resolve(statusCode.value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        if (status.is5xxServerError()) {
            log.error("Framework error on {}", path(request), ex);
        }

        String message = status.is5xxServerError()
                ? "An unexpected error occurred"
                : (ex.getMessage() != null ? ex.getMessage() : status.getReasonPhrase());

        return apiError(status, message, request, null);
    }

    // ------------------------------------------------------------- shared

    private ResponseEntity<Object> apiError(HttpStatus status, String message,
                                            WebRequest request, Map<String, String> fieldErrors) {
        ApiError error = ApiError.builder()
                .timestamp(Instant.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message != null ? message : status.getReasonPhrase())
                .path(path(request))
                .fieldErrors(fieldErrors)
                .build();
        return ResponseEntity.status(status).body(error);
    }

    private String path(WebRequest request) {
        if (request instanceof ServletWebRequest servletRequest) {
            return servletRequest.getRequest().getRequestURI();
        }
        String description = request.getDescription(false);
        return description.startsWith("uri=") ? description.substring(4) : description;
    }
}
