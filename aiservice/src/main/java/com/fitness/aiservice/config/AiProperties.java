package com.fitness.aiservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.net.URI;
import java.time.Duration;

/**
 * Every tunable of this service, bound from {@code fitness.ai.*} through constructors.
 *
 * <p>This replaces fourteen {@code @Value} fields that were spread over six classes. Bound
 * once at startup into immutable records, the configuration is type-checked (a duration is a
 * {@link Duration}, not a string), has its defaults in one place, and is handed to each class
 * through its constructor - so a unit test simply constructs the record it needs.
 *
 * <p>{@code @DefaultValue} on a nested record with no value means "create it with its own
 * defaults" when the whole block is absent from the configuration.
 */
@ConfigurationProperties("fitness.ai")
public record AiProperties(@DefaultValue Gemini gemini, @DefaultValue Rag rag) {

    /**
     * @param apiKey     Google AI Studio key; blank or the placeholder means "not configured"
     * @param model      {@code gemini-1.5-flash}, the old default, has been retired by Google
     * @param baseUrl    overridable so tests can point the client at a local stub
     * @param timeout    per-request timeout; generation is slow, so it is generous
     * @param maxRetries extra attempts after a 429 or 5xx
     */
    public record Gemini(
            @DefaultValue("") String apiKey,
            @DefaultValue("gemini-2.5-flash") String model,
            @DefaultValue("https://generativelanguage.googleapis.com") URI baseUrl,
            @DefaultValue("45s") Duration timeout,
            @DefaultValue("2") int maxRetries,
            @DefaultValue("0.3") double temperature) {

        private static final String PLACEHOLDER = "demo-api-key";

        public boolean configured() {
            return apiKey != null && !apiKey.isBlank() && !PLACEHOLDER.equals(apiKey);
        }
    }

    public record Rag(@DefaultValue Chunking chunking, @DefaultValue Retrieval retrieval,
                      @DefaultValue VectorStore vectorStore) {
    }

    /** Sizes are in WordPiece tokens of the embedding model, not characters. */
    public record Chunking(
            @DefaultValue("180") int maxSegmentTokens,
            @DefaultValue("36") int maxOverlapTokens,
            @DefaultValue("80") int minChunkChars) {
    }

    /** LangChain4j relevance = (cosine + 1) / 2, so 0.5 filters nothing; 0.65 is cosine 0.30. */
    public record Retrieval(
            @DefaultValue("0.65") double minRelevance,
            @DefaultValue("4") int maxResults) {
    }

    public record VectorStore(@DefaultValue("in-memory") String type, @DefaultValue Pgvector pgvector) {
    }

    public record Pgvector(
            @DefaultValue("localhost") String host,
            @DefaultValue("5433") int port,
            @DefaultValue("fitness_ai_db") String database,
            @DefaultValue("postgres") String user,
            @DefaultValue("postgres") String password,
            @DefaultValue("fitness_knowledge_vectors") String table) {
    }
}
