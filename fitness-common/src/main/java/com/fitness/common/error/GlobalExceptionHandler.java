package com.fitness.common.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns exceptions raised inside a controller call into problem responses.
 *
 * <h2>Why extend {@link ResponseEntityExceptionHandler}</h2>
 * The {@code DispatcherServlet} consults its {@code HandlerExceptionResolver}s in order, and
 * the one that runs {@code @ExceptionHandler} methods comes <em>before</em> the one that
 * knows framework exceptions. A bare advice with {@code @ExceptionHandler(Exception.class)}
 * therefore swallows an unmatched URL, a wrong HTTP verb and an unsupported content type
 * and turns all of them into 500. The base class declares a typed handler for each of those
 * framework exceptions; a typed handler is more specific than {@code Exception}, so it wins
 * and the correct 404 / 405 / 415 survives. Every one of them is funnelled through
 * {@link #handleExceptionInternal}, overridden below so that framework errors get the same
 * decorations as ours.
 *
 * <h2>Where this sits</h2>
 * This advice only sees exceptions thrown after a request was routed to a handler. Errors
 * in the filter chain are caught by {@link ErrorHandlingFilter}; anything the container
 * itself rejects is rendered by {@link ProblemErrorController}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ------------------------------------------------------------------ domain

    @ExceptionHandler(FitnessException.class)
    public ResponseEntity<ProblemDetail> handleFitness(FitnessException ex, HttpServletRequest request) {
        ErrorCode code = ex.errorCode();
        if (code.status().is5xxServerError()) {
            log.warn("{} on {}: {}", code, request.getRequestURI(), ex.getMessage(), ex.getCause());
        } else {
            log.debug("{} on {}: {}", code, request.getRequestURI(), ex.getMessage());
        }
        ProblemDetail problem = Problems.withProperties(
                Problems.of(code, ex.getMessage(), request.getRequestURI()), ex.properties());
        return ResponseEntity.status(code.status()).body(problem);
    }

    /** Bean Validation on a {@code @Validated} service or component method (not a controller). */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex,
                                                                   HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(violation -> fieldErrors.putIfAbsent(
                lastNode(violation.getPropertyPath().toString()), violation.getMessage()));
        return validationProblem(fieldErrors, request.getRequestURI());
    }

    /**
     * Two transactions updated the same row at once and JPA's {@code @Version} check caught
     * it at flush time. The loser gets 409 and can retry against the fresh state.
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(OptimisticLockingFailureException ex,
                                                              HttpServletRequest request) {
        log.info("Optimistic lock conflict on {}: {}", request.getRequestURI(), ex.getMessage());
        return respond(ErrorCode.CONCURRENT_MODIFICATION,
                "The resource was changed by a concurrent request. Reload it and try again.", request);
    }

    /**
     * A unique or foreign-key constraint fired. The database is the only place such a rule
     * can be enforced without a race, so this is expected, not exceptional. The driver
     * message names tables and columns: it is logged, never returned.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrity(DataIntegrityViolationException ex,
                                                             HttpServletRequest request) {
        log.info("Constraint violation on {}: {}", request.getRequestURI(),
                ex.getMostSpecificCause().getMessage());
        return respond(ErrorCode.DUPLICATE_RESOURCE, "The request conflicts with existing data.", request);
    }

    /**
     * Thrown by {@code @PreAuthorize} on a controller or service method. It must be handled
     * here: the catch-all below would otherwise claim it and answer 500, because method
     * security fires inside the handler, after Spring Security's own filters have finished.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return respond(ErrorCode.ACCESS_DENIED, "You do not have permission to perform this action.", request);
    }

    /**
     * A failed login ({@code BadCredentialsException}) keeps its message, which is written to
     * be shown - "Invalid email or password." - and deliberately does not say which was wrong.
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        String detail = ex instanceof BadCredentialsException ? ex.getMessage() : "Authentication is required.";
        return respond(ErrorCode.UNAUTHENTICATED, detail, request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        ErrorCode code = ExceptionClassifier.classify(ex);
        log.error("Unhandled {} on {} {}", ex.getClass().getSimpleName(),
                request.getMethod(), request.getRequestURI(), ex);
        return respond(code, ex.getMessage(), request);
    }

    // --------------------------------------------------------------- framework

    /** {@code @Valid @RequestBody} failed. Reports every field, not just the first. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        // Class-level constraints (cross-field rules) report against the object, not a field.
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> fieldErrors.putIfAbsent(error.getObjectName(), error.getDefaultMessage()));
        return ResponseEntity.badRequest().body(validationProblem(fieldErrors, path(request)).getBody());
    }

    /**
     * A constraint directly on a controller parameter - {@code @RequestParam @Max(100) int size}
     * - failed. Since Spring 6.1 MVC validates these itself, without {@code @Validated} on the
     * class, and reports them through this exception.
     */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers,
                                                                            HttpStatusCode status,
                                                                            WebRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getAllValidationResults().forEach(result -> {
            String parameter = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().forEach(error ->
                    fieldErrors.putIfAbsent(parameter != null ? parameter : "argument", error.getDefaultMessage()));
        });
        return ResponseEntity.badRequest().body(validationProblem(fieldErrors, path(request)).getBody());
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex,
                                                             @Nullable Object body,
                                                             HttpHeaders headers,
                                                             HttpStatusCode statusCode,
                                                             WebRequest request) {
        ErrorCode code = ErrorCode.fromStatus(statusCode.value());
        ProblemDetail problem = body instanceof ProblemDetail existing
                ? existing
                : ProblemDetail.forStatusAndDetail(statusCode, ex.getMessage());

        if (statusCode.is5xxServerError()) {
            log.error("Framework error on {}", path(request), ex);
            problem.setDetail(Problems.OPAQUE_SERVER_ERROR);
        }
        problem.setTitle(code.title());
        if (problem.getInstance() == null) {
            problem.setInstance(java.net.URI.create(path(request)));
        }
        Problems.decorate(problem, code);
        return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
    }

    // ------------------------------------------------------------------ helpers

    private static ResponseEntity<ProblemDetail> respond(ErrorCode code, String detail, HttpServletRequest request) {
        return ResponseEntity.status(code.status()).body(Problems.of(code, detail, request.getRequestURI()));
    }

    private static ResponseEntity<ProblemDetail> validationProblem(Map<String, String> fieldErrors, String path) {
        ProblemDetail problem = Problems.of(ErrorCode.VALIDATION_FAILED, "Request validation failed.", path);
        problem.setProperty("fieldErrors", fieldErrors);
        return ResponseEntity.badRequest().body(problem);
    }

    /** "updateProfile.request.weightKg" -> "weightKg". */
    private static String lastNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        return dot >= 0 ? propertyPath.substring(dot + 1) : propertyPath;
    }

    private static String path(WebRequest request) {
        if (request instanceof ServletWebRequest servletRequest) {
            return servletRequest.getRequest().getRequestURI();
        }
        String description = request.getDescription(false);
        return description.startsWith("uri=") ? description.substring(4) : description;
    }
}
