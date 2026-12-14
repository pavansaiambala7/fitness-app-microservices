package com.fitness.common.error;

/**
 * A service this one depends on is down or too slow. Maps to 503 or 504 so the client
 * can tell "retrying may help" apart from "this request is wrong".
 */
public final class UpstreamServiceException extends FitnessException {

    public UpstreamServiceException(ErrorCode errorCode, String message, Throwable cause) {
        super(requireUpstreamCode(errorCode), message, cause);
    }

    public static UpstreamServiceException unavailable(String serviceId, Throwable cause) {
        return new UpstreamServiceException(ErrorCode.UPSTREAM_UNAVAILABLE,
                "Service " + serviceId + " is unavailable", cause);
    }

    public static UpstreamServiceException timeout(String serviceId, Throwable cause) {
        return new UpstreamServiceException(ErrorCode.UPSTREAM_TIMEOUT,
                "Service " + serviceId + " did not respond in time", cause);
    }

    private static ErrorCode requireUpstreamCode(ErrorCode code) {
        if (code != ErrorCode.UPSTREAM_UNAVAILABLE && code != ErrorCode.UPSTREAM_TIMEOUT) {
            throw new IllegalArgumentException("Not an upstream error code: " + code);
        }
        return code;
    }
}
