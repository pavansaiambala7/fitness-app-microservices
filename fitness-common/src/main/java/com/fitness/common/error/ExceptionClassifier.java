package com.fitness.common.error;

import org.springframework.web.client.RestClientResponseException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;

/**
 * Maps an exception that escaped every handler to the most honest error code.
 *
 * <p>Networking failures are usually wrapped several layers deep - a
 * {@code ConnectException} inside an {@code IOException} inside a framework exception - so
 * the whole cause chain is walked rather than just the outer type. The distinction matters
 * to clients: a 503 or 504 says "retry later", a 500 says "this is broken".
 */
public final class ExceptionClassifier {

    /** Guards against a cause chain that loops back on itself. */
    private static final int MAX_DEPTH = 16;

    private ExceptionClassifier() {
    }

    public static ErrorCode classify(Throwable error) {
        Throwable current = error;
        for (int depth = 0; current != null && depth < MAX_DEPTH; depth++) {
            ErrorCode code = classifyOne(current);
            if (code != null) {
                return code;
            }
            current = current.getCause();
        }
        return ErrorCode.INTERNAL_ERROR;
    }

    private static ErrorCode classifyOne(Throwable t) {
        // Pattern matching for switch over types (Java 21). Order matters: the
        // connect-timeout case must be tested before its supertype HttpTimeoutException.
        return switch (t) {
            case FitnessException fe -> fe.errorCode();
            // An HTTP client call answered 503/504 (e.g. the gateway's load balancer found no
            // instance). A guarded pattern - "case Type x when condition" - keeps it to those two.
            case RestClientResponseException e when e.getStatusCode().value() == 503 -> ErrorCode.UPSTREAM_UNAVAILABLE;
            case RestClientResponseException e when e.getStatusCode().value() == 504 -> ErrorCode.UPSTREAM_TIMEOUT;
            case HttpConnectTimeoutException ignored -> ErrorCode.UPSTREAM_UNAVAILABLE;
            case ConnectException ignored -> ErrorCode.UPSTREAM_UNAVAILABLE;
            case UnknownHostException ignored -> ErrorCode.UPSTREAM_UNAVAILABLE;
            case HttpTimeoutException ignored -> ErrorCode.UPSTREAM_TIMEOUT;
            case SocketTimeoutException ignored -> ErrorCode.UPSTREAM_TIMEOUT;
            case TimeoutException ignored -> ErrorCode.UPSTREAM_TIMEOUT;
            default -> null;
        };
    }
}
