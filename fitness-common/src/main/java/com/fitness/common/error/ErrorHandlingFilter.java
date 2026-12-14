package com.fitness.common.error;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * The safety net around the whole servlet filter chain.
 *
 * <p>{@code @RestControllerAdvice} is invoked by the {@code DispatcherServlet}, and only for
 * requests it has routed to a handler. An exception thrown by a <em>filter</em> - or by
 * anything a filter calls - never reaches the DispatcherServlet, so no advice sees it and
 * the container answers with its own HTML page. For a JSON API that is a broken contract.
 *
 * <p>A filter can only catch what the filters <em>after</em> it throw, which is why this
 * one sits immediately after the correlation-id filter: early enough to wrap Spring
 * Security and everything else, late enough that its log lines carry the request id.
 *
 * <p>{@link OncePerRequestFilter} guarantees one execution per request even when the
 * request is forwarded or included internally, which a raw {@code Filter} does not.
 */
public class ErrorHandlingFilter extends OncePerRequestFilter implements Ordered {

    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    private static final Logger log = LoggerFactory.getLogger(ErrorHandlingFilter.class);

    private final ProblemResponseWriter writer;

    public ErrorHandlingFilter(ProblemResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (Exception ex) {
            render(request, response, ex);
        }
    }

    private void render(HttpServletRequest request, HttpServletResponse response, Exception ex) throws IOException {
        // ServletException is just a wrapper; the interesting exception is underneath it.
        Throwable root = ex instanceof ServletException se && se.getRootCause() != null ? se.getRootCause() : ex;
        ErrorCode code = ExceptionClassifier.classify(root);

        if (code.status().is5xxServerError()) {
            log.error("Unhandled exception in the filter chain for {} {}", request.getMethod(),
                    request.getRequestURI(), root);
        } else {
            log.debug("Filter chain raised {} for {}", code, request.getRequestURI());
        }

        if (response.isCommitted()) {
            // Bytes are already on the wire; appending a JSON body would corrupt them.
            log.warn("Response already committed for {}; cannot write an error body", request.getRequestURI());
            return;
        }
        // Drops headers and buffered output a downstream filter had started writing.
        response.reset();
        writer.write(response, Problems.of(code, root.getMessage(), request.getRequestURI()));
    }
}
