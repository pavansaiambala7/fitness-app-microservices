package com.fitness.aiservice.controller;

import com.fitness.aiservice.config.EmbeddingConfig;
import com.fitness.aiservice.dto.ChunkDTO;
import com.fitness.aiservice.dto.RagChunkMatchDTO;
import com.fitness.aiservice.dto.RagQueryRequest;
import com.fitness.aiservice.model.Recommendation;
import com.fitness.aiservice.service.FitnessKnowledgeBaseService;
import com.fitness.aiservice.service.RecommendationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/recommendations")
public class RecommendationController {

    private final RecommendationService recommendationService;
    private final FitnessKnowledgeBaseService knowledgeBaseService;

    @Value("${rag.chunking.max-segment-tokens:180}")
    private int maxSegmentTokens;

    @Value("${rag.chunking.max-overlap-tokens:36}")
    private int maxOverlapTokens;

    /**
     * Kept for compatibility with existing clients. The path id must match the
     * caller: silently serving the caller's own data for someone else's id would
     * be confusing, and serving the requested id would be an access-control hole.
     */
    @GetMapping("/user/{userId}")
    public ResponseEntity<List<Recommendation>> getUserRecommendations(
            @RequestHeader("X-User-ID") String callerId,
            @PathVariable String userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        if (!callerId.equals(userId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(recommendationService.getUserRecommendations(callerId, page, size));
    }

    /** Recommendations for the caller, without needing to know their own id. */
    @GetMapping("/me")
    public ResponseEntity<List<Recommendation>> getMyRecommendations(
            @RequestHeader("X-User-ID") String userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(recommendationService.getUserRecommendations(userId, page, size));
    }

    @GetMapping("/activity/{activityId}")
    public ResponseEntity<Recommendation> getActivityRecommendation(
            @RequestHeader("X-User-ID") String userId,
            @PathVariable String activityId) {
        return ResponseEntity.ok(recommendationService.getActivityRecommendation(userId, activityId));
    }

    @GetMapping("/rag/chunks")
    public ResponseEntity<List<ChunkDTO>> getRagChunks(
            @RequestParam(required = false, defaultValue = "ALL") String category) {
        return ResponseEntity.ok(knowledgeBaseService.getAllChunks(category));
    }

    @PostMapping("/rag/query")
    public ResponseEntity<List<RagChunkMatchDTO>> queryRagChunks(@Valid @RequestBody RagQueryRequest request) {
        return ResponseEntity.ok(knowledgeBaseService.queryMatches(
                request.getQuery(),
                request.getCategory(),
                request.getMaxResults() != null ? request.getMaxResults() : 0,
                request.getMinScore()));
    }

    @PostMapping("/rag/reindex")
    public ResponseEntity<Map<String, Object>> reindexKnowledgeBase() {
        knowledgeBaseService.ingestKnowledgeBase();
        return ResponseEntity.ok(ragStats("Knowledge base reindexed."));
    }

    @GetMapping("/rag/stats")
    public ResponseEntity<Map<String, Object>> getRagStats() {
        return ResponseEntity.ok(ragStats(null));
    }

    private Map<String, Object> ragStats(String message) {
        List<ChunkDTO> all = knowledgeBaseService.getAllChunks("ALL");

        Map<String, Object> stats = new LinkedHashMap<>();
        if (message != null) {
            stats.put("status", "SUCCESS");
            stats.put("message", message);
        }
        stats.put("totalChunks", all.size());
        stats.put("workoutChunks", all.stream().filter(c -> "WORKOUT".equalsIgnoreCase(c.getCategory())).count());
        stats.put("dietChunks", all.stream().filter(c -> "DIET".equalsIgnoreCase(c.getCategory())).count());
        stats.put("sources", all.stream().map(ChunkDTO::getSource).distinct().sorted().toList());

        // Reported from the live configuration, not hardcoded - these used to be
        // literals that kept saying 600/120 whatever the service was actually using.
        stats.put("chunkingStrategy", "Markdown section split, then token-aware recursive split with overlap");
        stats.put("segmentSizeTokens", maxSegmentTokens);
        stats.put("overlapTokens", maxOverlapTokens);
        stats.put("embeddingModel", "all-MiniLM-L6-v2");
        stats.put("embeddingDimension", EmbeddingConfig.EMBEDDING_DIMENSION);
        stats.put("similarityMetric", "cosine (reported as LangChain4j relevance = (cosine + 1) / 2)");
        stats.put("minRelevanceThreshold", knowledgeBaseService.getConfiguredMinRelevance());
        stats.put("averageTokensPerChunk", all.isEmpty() ? 0
                : all.stream().mapToInt(ChunkDTO::getTokenCount).average().orElse(0));
        stats.put("maxTokensInAnyChunk", all.stream().mapToInt(ChunkDTO::getTokenCount).max().orElse(0));

        return stats;
    }
}
