package com.fitness.userservice.exception;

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
 * <p>Extends {@link ResponseEntityExceptionHandler} deliberately. A bare
 * {@code @RestControllerAdvice} with a catch-all {@code @ExceptionHandler(Exception.class)}
 * silently breaks the framework's own status codes: {@code ExceptionHandlerExceptionResolver}
 * runs before {@code DefaultHandlerExceptionResolver}, so the catch-all wins and
 * an unmatched URL ({@code NoResourceFoundException}), a wrong HTTP verb
 * ({@code HttpRequestMethodNotSupportedException}) and an unsupported content type
 * all come back as <b>500</b> instead of 404, 405 and 415.
 *
 * <p>The base class declares typed handlers for all of those, which are more
 * specific than {@code Exception} and therefore win the resolver's match. They
 * all funnel through {@link #handleExceptionInternal}, which is overridden here
 * so framework errors are rendered in the same {@link ApiError} shape as domain
 * errors.
 *
 * <p>This advice only sees exceptions raised once a request has reached the
 * DispatcherServlet. Failures earlier in the chain are caught by
 * {@link ErrorHandlingFilter}, and anything that reaches neither by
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

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<Object> handleDuplicate(DuplicateResourceException ex, WebRequest request) {
        return apiError(HttpStatus.CONFLICT, ex.getMessage(), request, null);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Object> handleIllegalArgument(IllegalArgumentException ex, WebRequest request) {
        return apiError(HttpStatus.BAD_REQUEST, ex.getMessage(), request, null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrity(DataIntegrityViolationException ex, WebRequest request) {
        // The driver message names columns and constraints; log it, do not return it.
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

    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(
            ServletRequestBindingException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {

        String message = ex instanceof MissingRequestHeaderException missing
                ? "Missing required header: " + missing.getHeaderName()
                : ex.getMessage();
        return apiError(HttpStatus.BAD_REQUEST, message, request, null);
    }

    /**
     * Every typed handler in the base class routes through here, so this is the one
     * place that decides what a framework error looks like on the wire.
     */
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

        // 4xx messages come from request validation and are safe to return; 5xx
        // messages can carry internal detail, so they are replaced.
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
        // WebRequest renders this as "uri=/api/..."; strip the prefix.
        String description = request.getDescription(false);
        return description.startsWith("uri=") ? description.substring(4) : description;
    }
}
