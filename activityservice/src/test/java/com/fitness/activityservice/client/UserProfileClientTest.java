package com.fitness.activityservice.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.http.ServiceEndpointResolver;
import com.fitness.common.http.ServiceHttpClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class UserProfileClientTest {

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile int status = 200;
    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.createContext("/api/users/", exchange -> {
            calls.incrementAndGet();
            sleep(150); // keep the first request in flight while the others arrive
            byte[] body = "{\"id\":\"u1\",\"weightKg\":80.0,\"age\":30,\"gender\":\"MALE\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private UserProfileClient client() {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        ServiceHttpClient http = new ServiceHttpClient("USER-SERVICE", ServiceEndpointResolver.fixed(base),
                ServiceHttpClient.newHttpClient(Duration.ofSeconds(1)), new ObjectMapper(), () -> null,
                Duration.ofSeconds(2), null);
        return new UserProfileClient(http, clock, Duration.ofSeconds(60));
    }

    @Test
    @DisplayName("Ten concurrent lookups for one user cause a single HTTP call")
    void singleFlight() {
        UserProfileClient client = client();
        List<CompletableFuture<Optional<UserProfile>>> lookups = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            lookups.add(client.findAsync("u1"));
        }

        lookups.forEach(lookup -> assertThat(lookup.join()).hasValueSatisfying(
                profile -> assertThat(profile.weightKg()).isEqualTo(80.0)));
        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("A cached profile is reused until the TTL expires")
    void ttl() {
        UserProfileClient client = client();
        client.findOrUnknown("u1");
        clock.advance(Duration.ofSeconds(30));
        client.findOrUnknown("u1");
        assertThat(calls).hasValue(1);

        clock.advance(Duration.ofSeconds(31));
        client.findOrUnknown("u1");
        assertThat(calls).hasValue(2);
    }

    @Test
    @DisplayName("Failures are not cached: the next lookup tries again")
    void failuresAreRetried() throws InterruptedException {
        status = 503;
        UserProfileClient client = client();

        assertThat(client.findOrUnknown("u1")).isEqualTo(UserProfile.UNKNOWN);
        Thread.sleep(200); // the failed entry is removed asynchronously
        status = 200;

        assertThat(client.findOrUnknown("u1").weightKg()).isEqualTo(80.0);
        assertThat(calls).hasValue(2);
    }

    @Test
    @DisplayName("The scheduled sweep evicts expired entries")
    void eviction() {
        UserProfileClient client = client();
        client.findOrUnknown("u1");
        assertThat(client.cachedEntries()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(2));
        client.evictExpired();
        assertThat(client.cachedEntries()).isZero();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant start) {
            now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
