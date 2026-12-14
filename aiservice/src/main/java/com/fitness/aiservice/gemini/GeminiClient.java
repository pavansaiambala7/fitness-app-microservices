package com.fitness.aiservice.gemini;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fitness.aiservice.config.AiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Calls Google's Gemini {@code generateContent} REST endpoint directly with the JDK
 * {@link HttpClient}, replacing the LangChain4j wrapper.
 *
 * <pre>
 * POST {baseUrl}/v1beta/models/{model}:generateContent
 * x-goog-api-key: ...
 * { "systemInstruction": {...}, "contents": [...], "generationConfig": { "responseSchema": {...} } }
 * </pre>
 *
 * <ul>
 *   <li><b>Structured output.</b> {@code responseMimeType = application/json} plus a
 *       {@code responseSchema} makes the model return JSON in a known shape, parsed straight
 *       into a record - no regex over prose.</li>
 *   <li><b>Retries with backoff.</b> 429 (rate limited) and 5xx (overloaded) are transient;
 *       they are retried with exponential backoff plus random jitter, so many clients hitting
 *       a limit together do not all retry at the same instant. {@code Retry-After} wins when
 *       the server sends it. A 400 (bad key, bad request) is not retried: it would fail the
 *       same way every time.</li>
 *   <li><b>The key goes in a header</b>, not the {@code ?key=} query string, which would land
 *       in access logs and exception messages.</li>
 * </ul>
 */
public class GeminiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);
    private static final Duration BASE_BACKOFF = Duration.ofMillis(500);
    private static final Duration MAX_BACKOFF = Duration.ofSeconds(8);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final AiProperties.Gemini settings;

    public GeminiClient(HttpClient httpClient, ObjectMapper objectMapper, AiProperties.Gemini settings) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.settings = settings;
    }

    public boolean isConfigured() {
        return settings.configured();
    }

    /**
     * Sends one prompt and parses the JSON answer into {@code type}.
     *
     * @param schema the Gemini response schema (OpenAPI subset) describing {@code type}
     */
    public <T> T generate(String systemPrompt, String userPrompt, Map<String, Object> schema, Class<T> type)
            throws GeminiException {
        if (!isConfigured()) {
            throw new GeminiException("Gemini API key is not configured", 0, false, null);
        }
        HttpRequest request = buildRequest(systemPrompt, userPrompt, schema);

        for (int attempt = 0; ; attempt++) {
            try {
                return parse(send(request), type);
            } catch (GeminiException e) {
                if (!e.retryable() || attempt >= settings.maxRetries()) {
                    throw e;
                }
                Duration delay = backoff(attempt, e);
                log.info("Gemini attempt {} failed ({}); retrying in {} ms", attempt + 1, e.getMessage(), delay.toMillis());
                sleep(delay);
            }
        }
    }

    private HttpRequest buildRequest(String systemPrompt, String userPrompt, Map<String, Object> schema)
            throws GeminiException {
        ObjectNode body = objectMapper.createObjectNode();
        body.putObject("systemInstruction").putArray("parts").addObject().put("text", systemPrompt);
        ArrayNode contents = body.putArray("contents");
        ObjectNode turn = contents.addObject();
        turn.put("role", "user");
        turn.putArray("parts").addObject().put("text", userPrompt);
        ObjectNode generation = body.putObject("generationConfig");
        generation.put("temperature", settings.temperature());
        generation.put("responseMimeType", "application/json");
        generation.set("responseSchema", objectMapper.valueToTree(schema));

        URI uri = settings.baseUrl().resolve("/v1beta/models/" + settings.model() + ":generateContent");
        try {
            return HttpRequest.newBuilder(uri)
                    .timeout(settings.timeout())
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", settings.apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
        } catch (IOException e) {
            throw new GeminiException("Could not serialise the request", 0, false, e);
        }
    }

    private HttpResponse<String> send(HttpRequest request) throws GeminiException {
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status == 200) {
                return response;
            }
            boolean retryable = status == 429 || status >= 500;
            Duration retryAfter = response.headers().firstValueAsLong("Retry-After")
                    .stream().mapToObj(Duration::ofSeconds).findFirst().orElse(null);
            throw new GeminiException("Gemini returned HTTP " + status, status, retryable, retryAfter, null);
        } catch (HttpTimeoutException e) {
            throw new GeminiException("Gemini timed out after " + settings.timeout().toSeconds() + "s", 0, true, e);
        } catch (IOException e) {
            throw new GeminiException("Could not reach Gemini: " + e.getMessage(), 0, true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GeminiException("Interrupted while calling Gemini", 0, false, e);
        }
    }

    /** {@code candidates[0].content.parts[0].text} holds the JSON the schema asked for. */
    private <T> T parse(HttpResponse<String> response, Class<T> type) throws GeminiException {
        try {
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode candidate = root.path("candidates").path(0);
            String finishReason = candidate.path("finishReason").asText("");
            JsonNode text = candidate.path("content").path("parts").path(0).path("text");
            if (text.isMissingNode() || text.asText().isBlank()) {
                // SAFETY, RECITATION or a blocked prompt: there is no answer to parse.
                throw new GeminiException("Gemini returned no content (finishReason=" + finishReason + ")",
                        200, false, null);
            }
            return objectMapper.readValue(text.asText(), type);
        } catch (IOException e) {
            throw new GeminiException("Gemini returned malformed JSON", 200, false, e);
        }
    }

    /**
     * Exponential backoff with "equal jitter": half the ceiling is guaranteed, half is random,
     * where ceiling = min(cap, base * 2^attempt). A server-sent Retry-After takes precedence.
     */
    static Duration backoff(int attempt, GeminiException error) {
        if (error.retryAfter().isPresent()) {
            Duration requested = error.retryAfter().get();
            return requested.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : requested;
        }
        long ceiling = Math.min(MAX_BACKOFF.toMillis(), BASE_BACKOFF.toMillis() << attempt);
        return Duration.ofMillis(ThreadLocalRandom.current().nextLong(ceiling / 2, ceiling + 1));
    }

    private static void sleep(Duration delay) throws GeminiException {
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GeminiException("Interrupted while backing off", 0, false, e);
        }
    }
}
