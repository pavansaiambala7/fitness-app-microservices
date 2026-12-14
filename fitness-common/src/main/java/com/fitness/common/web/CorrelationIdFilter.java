package com.fitness.common.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Gives every request a correlation id and exposes it to logging.
 *
 * <p>This is deliberately a plain {@link jakarta.servlet.Filter} - the raw Servlet API, no
 * Spring base class - registered through a {@code FilterRegistrationBean} so its order,
 * URL patterns and dispatcher types are explicit (see {@code CommonWebAutoConfiguration}).
 *
 * <p>The id is taken from the inbound {@value RequestContext#REQUEST_ID_HEADER} header when
 * a trusted hop (the gateway) already assigned one, so a single id follows a request from
 * the gateway through every service it touches and onto the RabbitMQ message it produces.
 * An inbound value is accepted only if it looks like an id: it is echoed into logs and
 * response headers, so arbitrary text would be a log-injection vector.
 *
 * <p>The MDC is thread-local and servlet containers reuse threads. Clearing it in
 * {@code finally} is not optional - without it the next request served by this thread
 * would log under the previous request's id.
 */
public class CorrelationIdFilter implements Filter {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{8,64}");
    private static final String ATTRIBUTE = CorrelationIdFilter.class.getName() + ".id";

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;

        String requestId = resolve(request);
        // Stored on the request so an ASYNC or ERROR re-dispatch of the same request
        // (DeferredResult, StreamingResponseBody, /error) logs under the same id.
        request.setAttribute(ATTRIBUTE, requestId);
        if (!response.containsHeader(RequestContext.REQUEST_ID_HEADER)) {
            response.setHeader(RequestContext.REQUEST_ID_HEADER, requestId);
        }

        MDC.put(RequestContext.MDC_REQUEST_ID, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(RequestContext.MDC_REQUEST_ID);
        }
    }

    private static String resolve(HttpServletRequest request) {
        if (request.getAttribute(ATTRIBUTE) instanceof String existing) {
            return existing;
        }
        String inbound = request.getHeader(RequestContext.REQUEST_ID_HEADER);
        if (inbound != null && SAFE_ID.matcher(inbound).matches()) {
            return inbound;
        }
        return UUID.randomUUID().toString();
    }
}
