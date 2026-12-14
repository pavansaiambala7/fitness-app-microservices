package com.fitness.aiservice.gemini;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.aiservice.config.AiProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The Gemini client against a local stand-in for Google's endpoint (JDK HttpServer). */
class GeminiClientTest {

    record Answer(String advice, List<String> tips) {
    }

    private static final String SUCCESS = """
            {"candidates":[{"content":{"parts":[{"text":"{\\"advice\\":\\"rest\\",\\"tips\\":[\\"sleep\\"]}"}]},
              "finishReason":"STOP"}]}
            """;

    private HttpServer server;
    /** Scripted responses, consumed one per request: status, body, optional Retry-After. */
    private final Queue<Object[]> script = new ConcurrentLinkedQueue<>();
    private final AtomicReference<HttpExchange> lastRequest = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            lastRequest.set(exchange);
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Object[] next = script.poll();
            int status = (int) next[0];
            byte[] body = ((String) next[1]).getBytes(StandardCharsets.UTF_8);
            if (next.length > 2) {
                exchange.getResponseHeaders().add("Retry-After", String.valueOf(next[2]));
            }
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

    private GeminiClient client(String apiKey, int maxRetries) {
        AiProperties.Gemini settings = new AiProperties.Gemini(apiKey, "gemini-test",
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofSeconds(5), maxRetries, 0.3);
        return new GeminiClient(HttpClient.newHttpClient(), new ObjectMapper(), settings);
    }

    private Answer call(GeminiClient client) throws GeminiException {
        return client.generate("system", "user", Map.of("type", "OBJECT"), Answer.class);
    }

    @Test
    @DisplayName("Parses the JSON answer and sends the key in a header, never in the URL")
    void success() throws Exception {
        script.add(new Object[]{200, SUCCESS});

        Answer answer = call(client("secret-key", 0));

        assertThat(answer).isEqualTo(new Answer("rest", List.of("sleep")));
        assertThat(lastRequest.get().getRequestURI().getPath()).isEqualTo("/v1beta/models/gemini-test:generateContent");
        assertThat(lastRequest.get().getRequestURI().getQuery()).isNull();
        assertThat(lastRequest.get().getRequestHeaders().getFirst("x-goog-api-key")).isEqualTo("secret-key");
        assertThat(lastBody.get()).contains("\"responseMimeType\":\"application/json\"", "\"systemInstruction\"");
    }

    @Test
    @DisplayName("A 429 is retried, honouring Retry-After, then succeeds")
    void retriesRateLimit() throws Exception {
        script.add(new Object[]{429, "{}", 0});
        script.add(new Object[]{503, "{}", 0});
        script.add(new Object[]{200, SUCCESS});

        assertThat(call(client("k", 2)).advice()).isEqualTo("rest");
        assertThat(requests).hasValue(3);
    }

    @Test
    @DisplayName("A 400 is not retried: it would fail the same way every time")
    void doesNotRetryClientErrors() {
        script.add(new Object[]{400, "{\"error\":{\"status\":\"INVALID_ARGUMENT\"}}"});

        assertThatThrownBy(() -> call(client("k", 3)))
                .isInstanceOfSatisfying(GeminiException.class, e -> {
                    assertThat(e.status()).isEqualTo(400);
                    assertThat(e.retryable()).isFalse();
                });
        assertThat(requests).hasValue(1);
    }

    @Test
    @DisplayName("Retries stop after maxRetries")
    void givesUp() {
        for (int i = 0; i < 5; i++) {
            script.add(new Object[]{503, "{}", 0});
        }
        assertThatThrownBy(() -> call(client("k", 1))).isInstanceOf(GeminiException.class);
        assertThat(requests).hasValue(2);
    }

    @Test
    @DisplayName("A blocked answer with no content is an error, not a NullPointerException")
    void blockedContent() {
        script.add(new Object[]{200, "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}"});

        assertThatThrownBy(() -> call(client("k", 0)))
                .isInstanceOf(GeminiException.class).hasMessageContaining("SAFETY");
    }

    @Test
    @DisplayName("Without a real key no request is made at all")
    void placeholderKey() {
        GeminiClient unconfigured = client("demo-api-key", 2);

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> call(unconfigured)).isInstanceOf(GeminiException.class);
        assertThat(requests).hasValue(0);
    }

    @Test
    @DisplayName("Backoff grows with each attempt and is capped")
    void backoff() {
        GeminiException plain = new GeminiException("x", 503, true, null);
        assertThat(GeminiClient.backoff(0, plain)).isBetween(Duration.ofMillis(250), Duration.ofMillis(500));
        assertThat(GeminiClient.backoff(10, plain)).isLessThanOrEqualTo(Duration.ofSeconds(8));
        assertThat(GeminiClient.backoff(0, new GeminiException("x", 429, true, Duration.ofSeconds(3), null)))
                .isEqualTo(Duration.ofSeconds(3));
    }
}
