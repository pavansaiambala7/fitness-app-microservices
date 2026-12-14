package com.fitness.common.http;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.web.RequestContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the client against a real HTTP server on a loopback port - the JDK's own
 * {@link HttpServer}, so no stub library is needed. Real sockets are the only way to test
 * timeouts and refused connections honestly.
 */
class ServiceHttpClientTest {

    record Profile(String id, Double weightKg) {
    }

    private HttpServer server;
    private final Map<String, String> lastHeaders = new ConcurrentHashMap<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/users/u1", exchange -> respond(exchange, 200, "{\"id\":\"u1\",\"weightKg\":72.5}"));
        server.createContext("/api/users/missing", exchange -> respond(exchange, 404, "{}"));
        server.createContext("/api/users/broken", exchange -> respond(exchange, 500, "{\"detail\":\"boom\"}"));
        server.createContext("/api/users/garbage", exchange -> respond(exchange, 200, "not json"));
        server.createContext("/api/users/slow", exchange -> {
            sleep(1500);
            respond(exchange, 200, "{\"id\":\"slow\"}");
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        MDC.clear();
    }

    @Test
    @DisplayName("2xx is parsed into Success")
    void success() {
        HttpOutcome<Profile> outcome = client(Duration.ofSeconds(2)).get("/api/users/{id}", Profile.class, "u1");

        assertThat(outcome).isEqualTo(new HttpOutcome.Success<>(new Profile("u1", 72.5)));
        assertThat(outcome.toOptional()).contains(new Profile("u1", 72.5));
    }

    @Test
    @DisplayName("404 is a NotFound value, not an exception")
    void notFound() {
        assertThat(client(Duration.ofSeconds(2)).get("/api/users/{id}", Profile.class, "missing"))
                .isInstanceOf(HttpOutcome.NotFound.class);
    }

    @Test
    @DisplayName("5xx is a Failure carrying the status")
    void serverError() {
        HttpOutcome<Profile> outcome = client(Duration.ofSeconds(2)).get("/api/users/{id}", Profile.class, "broken");

        assertThat(outcome).isInstanceOfSatisfying(HttpOutcome.Failure.class,
                failure -> assertThat(failure.status()).isEqualTo(500));
    }

    @Test
    @DisplayName("An unparseable body is a Failure, not a crash")
    void unparseableBody() {
        assertThat(client(Duration.ofSeconds(2)).get("/api/users/{id}", Profile.class, "garbage"))
                .isInstanceOf(HttpOutcome.Failure.class);
    }

    @Test
    @DisplayName("A server that stalls past the request timeout yields a timeout Failure")
    void requestTimeout() {
        HttpOutcome<Profile> outcome = client(Duration.ofMillis(300)).get("/api/users/{id}", Profile.class, "slow");

        assertThat(outcome).isInstanceOfSatisfying(HttpOutcome.Failure.class,
                failure -> assertThat(failure.isTimeout()).isTrue());
    }

    @Test
    @DisplayName("A refused connection yields a Failure with status 0")
    void connectionRefused() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort(); // free a port, then call it with nothing listening
        }
        ServiceHttpClient client = new ServiceHttpClient("USER-SERVICE",
                ServiceEndpointResolver.fixed(URI.create("http://127.0.0.1:" + closedPort)),
                ServiceHttpClient.newHttpClient(Duration.ofSeconds(1)), new ObjectMapper(), () -> null,
                Duration.ofSeconds(1), null);

        assertThat(client.get("/api/users/{id}", Profile.class, "u1"))
                .isInstanceOfSatisfying(HttpOutcome.Failure.class, failure -> assertThat(failure.status()).isZero());
    }

    @Test
    @DisplayName("The correlation id and the service token travel with the request")
    void propagatesContext() {
        server.createContext("/api/users/echo", exchange -> {
            lastHeaders.put("requestId", String.valueOf(exchange.getRequestHeaders().getFirst(RequestContext.REQUEST_ID_HEADER)));
            lastHeaders.put("auth", String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            respond(exchange, 200, "{\"id\":\"echo\"}");
        });
        MDC.put(RequestContext.MDC_REQUEST_ID, "req-12345678");

        client(Duration.ofSeconds(2)).get("/api/users/{id}", Profile.class, "echo");

        assertThat(lastHeaders).containsEntry("requestId", "req-12345678")
                .containsEntry("auth", "Bearer service-token");
    }

    @Test
    @DisplayName("Path variables are URL-encoded, so an id cannot inject a path segment")
    void encodesPathVariables() {
        server.createContext("/api/users/a%2Fb", exchange -> respond(exchange, 200, "{\"id\":\"encoded\"}"));

        HttpOutcome<Profile> outcome = client(Duration.ofSeconds(2)).get("/api/users/{id}", Profile.class, "a/b");

        assertThat(outcome).isNotInstanceOf(HttpOutcome.Success.class)
                .as("'a/b' must not be routed to /api/users/a/b");
    }

    @Test
    @DisplayName("The async variant completes with the same outcomes")
    void async() {
        HttpOutcome<Profile> outcome = client(Duration.ofSeconds(2))
                .getAsync("/api/users/{id}", Profile.class, "u1").join();

        assertThat(outcome.toOptional()).contains(new Profile("u1", 72.5));
    }

    @Test
    @DisplayName("After repeated failures the circuit opens and calls fail fast without a request")
    void circuitBreakerFailsFast() {
        java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/api/users/flaky", exchange -> {
            hits.incrementAndGet();
            respond(exchange, 503, "{}");
        });
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        CircuitBreaker breaker = new CircuitBreaker("USER-SERVICE", 3, Duration.ofMinutes(1), java.time.Clock.systemUTC());
        ServiceHttpClient guarded = new ServiceHttpClient("USER-SERVICE", ServiceEndpointResolver.fixed(base),
                ServiceHttpClient.newHttpClient(Duration.ofSeconds(1)), new ObjectMapper(), () -> null,
                Duration.ofSeconds(2), breaker);

        for (int i = 0; i < 10; i++) {
            assertThat(guarded.get("/api/users/{id}", Profile.class, "flaky")).isInstanceOf(HttpOutcome.Failure.class);
        }

        assertThat(hits).as("only the calls before the circuit opened reached the server").hasValue(3);
        assertThat(breaker.stateName()).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("A 404 counts as a healthy answer, not a failure")
    void notFoundKeepsCircuitClosed() {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        CircuitBreaker breaker = new CircuitBreaker("USER-SERVICE", 1, Duration.ofMinutes(1), java.time.Clock.systemUTC());
        ServiceHttpClient guarded = new ServiceHttpClient("USER-SERVICE", ServiceEndpointResolver.fixed(base),
                ServiceHttpClient.newHttpClient(Duration.ofSeconds(1)), new ObjectMapper(), () -> null,
                Duration.ofSeconds(2), breaker);

        guarded.get("/api/users/{id}", Profile.class, "missing");

        assertThat(breaker.stateName()).isEqualTo("CLOSED");
    }

    private ServiceHttpClient client(Duration requestTimeout) {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        return new ServiceHttpClient("USER-SERVICE", ServiceEndpointResolver.fixed(base),
                ServiceHttpClient.newHttpClient(Duration.ofSeconds(1)), new ObjectMapper(),
                () -> "service-token", requestTimeout, null);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
