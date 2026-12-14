package com.fitness.common.web;

/**
 * Names shared by everything that reads or writes per-request diagnostic context.
 *
 * <p>The {@link org.slf4j.MDC MDC} (Mapped Diagnostic Context) is a thread-local map that
 * the logging framework appends to every line. Putting the request id there once, at the
 * edge of the request, means every log statement on that thread - in a controller, a
 * service, a repository - carries it without being passed around as a parameter.
 */
public final class RequestContext {

    /** HTTP header and RabbitMQ message header carrying the correlation id. */
    public static final String REQUEST_ID_HEADER = "X-Request-ID";

    /** MDC key for the correlation id. Referenced by the log pattern as {@code %X{requestId}}. */
    public static final String MDC_REQUEST_ID = "requestId";

    /** MDC key for the authenticated subject. Referenced by the log pattern as {@code %X{userId}}. */
    public static final String MDC_USER_ID = "userId";

    private RequestContext() {
    }
}
