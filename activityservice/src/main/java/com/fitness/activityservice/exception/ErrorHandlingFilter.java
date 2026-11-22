package com.fitness.activityservice.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Error-handling middleware: the outermost wrapper around the servlet filter chain.
 *
 * <p>This exists because {@code @RestControllerAdvice} cannot see it. Advice is
 * invoked by the {@code DispatcherServlet}'s {@code HandlerExceptionResolver},
 * which only runs once a request has been routed to a handler. Anything thrown
 * <em>earlier</em> - in a filter, during request parsing, by a servlet container
 * component - never reaches a handler, so no advice is consulted and the
 * container renders its own HTML error page instead. For a JSON API that is a
 * broken contract: the client suddenly gets HTML where it expected an
 * {@link ApiError}.
 *
 * <p>Registered at {@link Ordered#HIGHEST_PRECEDENCE} so it wraps every other
 * filter. A filter can only catch what filters <em>below</em> it throw, so the
 * net has to be the first thing in the chain.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
@RequiredArgsConstructor
public class ErrorHandlingFilter extends OncePerRequestFilter {

    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            filterChain.doFilter(request, response);
        } catch (Exception ex) {
            writeErrorResponse(request, response, ex);
        }
    }

    private void writeErrorResponse(HttpServletRequest request,
                                    HttpServletResponse response,
                                    Exception ex) throws IOException {
        // Only reached when nothing downstream handled it, so this is genuinely
        // unexpected and always worth a full stack trace in the log.
        log.error("Unhandled exception in the filter chain for {} {}",
                request.getMethod(), request.getRequestURI(), ex);

        if (response.isCommitted()) {
            // Bytes are already on the wire. Writing now would append a JSON body to
            // a partially sent response and corrupt it; the container will close the
            // connection and the client will see a truncated response, which is the
            // best available outcome.
            log.warn("Response already committed for {}; cannot render an error body",
                    request.getRequestURI());
            return;
        }

        // Discards any headers and buffered content a downstream filter had started
        // writing, so the error body is not appended to a half-written response.
        response.reset();
        response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        ApiError body = ApiError.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .error(HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase())
                // Deliberately opaque. The cause is in the log; exception messages at
                // this depth leak driver errors, hostnames and internal paths.
                .message("An unexpected error occurred")
                .path(request.getRequestURI())
                .build();

        objectMapper.writeValue(response.getOutputStream(), body);
        response.flushBuffer();
    }
}
