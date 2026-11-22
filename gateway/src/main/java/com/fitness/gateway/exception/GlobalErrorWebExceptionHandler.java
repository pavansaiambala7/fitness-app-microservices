package com.fitness.gateway.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.boot.autoconfigure.web.reactive.error.AbstractErrorWebExceptionHandler;
import org.springframework.boot.web.reactive.error.ErrorAttributes;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.*;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * Gateway-wide error handler.
 *
 * <p>WebFlux has no {@code @RestControllerAdvice} equivalent for errors raised
 * outside a controller - which is everything at a gateway, since routing,
 * security and the filter chain all sit before any handler. Overriding the
 * default {@link AbstractErrorWebExceptionHandler} at an order ahead of Spring's
 * own is the supported way to shape those responses.
 *
 * <p>The goal is that a client sees one consistent error body whatever failed,
 * and that internal detail (stack frames, upstream hostnames, driver messages)
 * never crosses the edge.
 */
@Component
@Order(-2)
@Slf4j
public class GlobalErrorWebExceptionHandler extends AbstractErrorWebExceptionHandler {

    public GlobalErrorWebExceptionHandler(ErrorAttributes errorAttributes,
                                          WebProperties webProperties,
                                          ApplicationContext applicationContext,
                                          ServerCodecConfigurer codecConfigurer) {
        super(errorAttributes, webProperties.getResources(), applicationContext);
        setMessageWriters(codecConfigurer.getWriters());
        setMessageReaders(codecConfigurer.getReaders());
    }

    @Override
    protected RouterFunction<ServerResponse> getRoutingFunction(ErrorAttributes errorAttributes) {
        return RouterFunctions.route(RequestPredicates.all(), this::renderError);
    }

    private Mono<ServerResponse> renderError(ServerRequest request) {
        Throwable error = getError(request);
        HttpStatus status = mapStatus(error);
        String path = request.path();

        if (status.is5xxServerError()) {
            log.error("Gateway error on {} {}", request.method(), path, error);
        } else {
            log.debug("Gateway returned {} on {} {}: {}", status.value(), request.method(), path, error.toString());
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", clientSafeMessage(status, error));
        body.put("path", path);

        return ServerResponse.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body);
    }

    private HttpStatus mapStatus(Throwable error) {
        if (error instanceof org.springframework.web.server.ResponseStatusException rse) {
            HttpStatus resolved = HttpStatus.resolve(rse.getStatusCode().value());
            return resolved != null ? resolved : HttpStatus.INTERNAL_SERVER_ERROR;
        }
        // A downstream service that is down or slow is a 503/504, not a 500 - the
        // distinction tells the client whether retrying is worth anything.
        if (error instanceof ConnectException
                || error instanceof java.net.UnknownHostException) {
            return HttpStatus.SERVICE_UNAVAILABLE;
        }
        if (error instanceof TimeoutException) {
            return HttpStatus.GATEWAY_TIMEOUT;
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private String clientSafeMessage(HttpStatus status, Throwable error) {
        return switch (status) {
            case SERVICE_UNAVAILABLE -> "An upstream service is unavailable. Please try again shortly.";
            case GATEWAY_TIMEOUT -> "An upstream service did not respond in time.";
            case INTERNAL_SERVER_ERROR -> "An unexpected error occurred.";
            // 4xx messages come from our own validation and are safe to pass through.
            default -> error.getMessage() != null ? error.getMessage() : status.getReasonPhrase();
        };
    }
}
