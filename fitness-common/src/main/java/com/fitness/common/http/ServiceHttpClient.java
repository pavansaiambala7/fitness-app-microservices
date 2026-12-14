package com.fitness.common.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.security.ServiceTokenProvider;
import com.fitness.common.web.RequestContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * A small JSON-over-HTTP client for calling another service of this platform, built
 * directly on {@link java.net.http.HttpClient} (Java 11+).
 *
 * <p>It replaces a Spring {@code WebClient} that pulled in the whole reactive stack only to
 * call {@code .block()} on every request. The JDK client is enough here and makes every
 * networking decision visible:
 *
 * <ul>
 *   <li><b>Timeouts at two levels.</b> The {@code HttpClient} has a <em>connect</em> timeout
 *       (how long to wait for the TCP handshake); each request has its own <em>request</em>
 *       timeout (how long to wait for the response headers). Without the second, a server
 *       that accepts the connection and then stalls would hold the calling thread forever.</li>
 *   <li><b>Connection reuse.</b> One {@code HttpClient} instance is shared; it keeps a pool
 *       of keep-alive connections, so repeated calls skip the TCP and TLS handshakes.</li>
 *   <li><b>Streaming parse.</b> The body is read as an {@code InputStream} and parsed by
 *       Jackson as it arrives, instead of being buffered into a {@code String} first.</li>
 *   <li><b>Context propagation.</b> The correlation id from the MDC and a service bearer
 *       token are attached to every request.</li>
 * </ul>
 *
 * Every outcome - including refused connections and timeouts - comes back as an
 * {@link HttpOutcome} value; this class never throws for a network problem.
 */
public class ServiceHttpClient {

    private static final Logger log = LoggerFactory.getLogger(ServiceHttpClient.class);

    private final String serviceId;
    private final ServiceEndpointResolver resolver;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final ServiceTokenProvider tokenProvider;
    private final Duration requestTimeout;
    private final CircuitBreaker breaker;

    /**
     * @param breaker may be null for no circuit breaking (tests); production clients get one
     */
    public ServiceHttpClient(String serviceId, ServiceEndpointResolver resolver, HttpClient httpClient,
                             ObjectMapper objectMapper, ServiceTokenProvider tokenProvider,
                             Duration requestTimeout, CircuitBreaker breaker) {
        this.serviceId = serviceId;
        this.resolver = resolver;
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.tokenProvider = tokenProvider;
        this.requestTimeout = requestTimeout;
        this.breaker = breaker;
    }

    /** Builds the shared JDK client. One per application, not one per request. */
    public static HttpClient newHttpClient(Duration connectTimeout) {
        return HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                // Internal traffic is plain HTTP; HTTP/1.1 avoids an h2c upgrade attempt.
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** Blocking GET. Safe to call from any thread; never throws for an HTTP or network failure. */
    public <T> HttpOutcome<T> get(String pathTemplate, Class<T> type, Object... uriVariables) {
        if (breaker != null && !breaker.tryAcquire()) {
            return circuitOpen();
        }
        return record(send(pathTemplate, type, uriVariables));
    }

    private <T> HttpOutcome<T> send(String pathTemplate, Class<T> type, Object... uriVariables) {
        HttpRequest request;
        try {
            request = buildGet(pathTemplate, uriVariables);
        } catch (RuntimeException e) { // unresolvable service id
            return new HttpOutcome.Failure<>(0, e.getMessage(), e);
        }
        try {
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            return toOutcome(response, type);
        } catch (IOException e) {
            // HttpTimeoutException and ConnectException are both IOExceptions.
            return failure(request, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new HttpOutcome.Failure<>(0, "interrupted", e);
        }
    }

    /**
     * Non-blocking GET using {@link HttpClient#sendAsync}. The calling thread returns
     * immediately; the response is handled on the client's executor when it arrives. Used
     * where many lookups should overlap rather than run one after another.
     */
    public <T> CompletableFuture<HttpOutcome<T>> getAsync(String pathTemplate, Class<T> type, Object... uriVariables) {
        if (breaker != null && !breaker.tryAcquire()) {
            return CompletableFuture.completedFuture(circuitOpen());
        }
        HttpRequest request;
        try {
            request = buildGet(pathTemplate, uriVariables);
        } catch (RuntimeException e) { // unresolvable service id
            return CompletableFuture.completedFuture(record(new HttpOutcome.Failure<>(0, e.getMessage(), e)));
        }
        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
                .thenApply(response -> toOutcome(response, type))
                .exceptionally(error -> failure(request,
                        error instanceof CompletionException && error.getCause() != null ? error.getCause() : error))
                .thenApply(this::record);
    }

    /**
     * Feeds the outcome to the circuit breaker. Only "the service is unwell" counts as a
     * failure: no response at all, or a 5xx. A 404 or 403 means the service answered.
     */
    private <T> HttpOutcome<T> record(HttpOutcome<T> outcome) {
        if (breaker != null) {
            boolean unhealthy = outcome instanceof HttpOutcome.Failure<T>(int status, String reason, Throwable cause)
                    && (status == 0 || status >= 500);
            if (unhealthy) {
                breaker.onFailure();
            } else {
                breaker.onSuccess();
            }
        }
        return outcome;
    }

    private <T> HttpOutcome<T> circuitOpen() {
        return new HttpOutcome.Failure<>(0, "circuit " + breaker.name() + " is open; not calling " + serviceId, null);
    }

    private HttpRequest buildGet(String pathTemplate, Object... uriVariables) {
        URI base = resolver.resolve(serviceId);
        URI uri = UriComponentsBuilder.fromUri(base)
                .path(pathTemplate)
                .buildAndExpand(uriVariables)
                .encode()
                .toUri();

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(requestTimeout)
                .header("Accept", "application/json")
                .GET();

        String requestId = MDC.get(RequestContext.MDC_REQUEST_ID);
        if (requestId != null) {
            builder.header(RequestContext.REQUEST_ID_HEADER, requestId);
        }
        String token = tokenProvider != null ? tokenProvider.currentToken() : null;
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder.build();
    }

    private <T> HttpOutcome<T> toOutcome(HttpResponse<InputStream> response, Class<T> type) {
        // try-with-resources: the stream must be closed or the pooled connection leaks.
        try (InputStream body = response.body()) {
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return new HttpOutcome.Success<>(objectMapper.readValue(body, type));
            }
            if (status == 404) {
                return new HttpOutcome.NotFound<>();
            }
            return new HttpOutcome.Failure<>(status, serviceId + " returned HTTP " + status, null);
        } catch (IOException e) {
            return new HttpOutcome.Failure<>(response.statusCode(), "Unreadable response from " + serviceId, e);
        }
    }

    private <T> HttpOutcome<T> failure(HttpRequest request, Throwable error) {
        log.debug("Call to {} {} failed: {}", serviceId, request.uri().getPath(), error.toString());
        return new HttpOutcome.Failure<>(0, error.getClass().getSimpleName() + " calling " + serviceId, error);
    }
}
