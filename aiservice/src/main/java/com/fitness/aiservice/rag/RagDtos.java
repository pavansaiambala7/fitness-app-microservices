package com.fitness.aiservice.rag;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

/** Request and response records of the knowledge-base API. Field names match the dashboard. */
public final class RagDtos {

    private RagDtos() {
    }

    public record Chunk(
            String id,
            String category,
            String source,
            String document,
            String section,
            String content,
            int charLength,
            int tokenCount,
            int chunkIndex,
            int totalChunks,
            Map<String, String> metadata) {
    }

    /**
     * @param score            LangChain4j relevance in [0,1]; 0.5 corresponds to cosine 0
     * @param cosineSimilarity the underlying cosine in [-1,1], exposed so thresholds can be tuned
     */
    public record ChunkMatch(
            String text,
            double score,
            double cosineSimilarity,
            String source,
            String document,
            String category,
            String section) {
    }

    public record QueryRequest(
            @NotBlank(message = "Query text is required")
            @Size(max = 1000, message = "Query must be at most 1000 characters") String query,
            String category,
            @Min(value = 1, message = "maxResults must be at least 1")
            @Max(value = 25, message = "maxResults must be at most 25") Integer maxResults,
            @DecimalMin(value = "0.0", message = "minScore must be between 0 and 1")
            @DecimalMax(value = "1.0", message = "minScore must be between 0 and 1") Double minScore) {
    }

    /** Index statistics. {@code status}/{@code message} are only present after a reindex. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Stats(
            String status,
            String message,
            int totalChunks,
            long workoutChunks,
            long dietChunks,
            List<String> sources,
            String chunkingStrategy,
            int segmentSizeTokens,
            int overlapTokens,
            String embeddingModel,
            int embeddingDimension,
            String similarityMetric,
            double minRelevanceThreshold,
            double averageTokensPerChunk,
            int maxTokensInAnyChunk) {
    }
}
