package com.fitness.aiservice.web;

import com.fitness.aiservice.config.AiProperties;
import com.fitness.aiservice.rag.FitnessKnowledgeBaseService;
import com.fitness.aiservice.rag.RagDtos;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inspection endpoints for the RAG knowledge base. */
@RestController
@RequestMapping("/api/recommendations/rag")
public class KnowledgeBaseController {

    static final int EMBEDDING_DIMENSION = 384; // all-MiniLM-L6-v2

    private final FitnessKnowledgeBaseService knowledgeBase;
    private final AiProperties properties;

    public KnowledgeBaseController(FitnessKnowledgeBaseService knowledgeBase, AiProperties properties) {
        this.knowledgeBase = knowledgeBase;
        this.properties = properties;
    }

    @GetMapping("/chunks")
    public List<RagDtos.Chunk> chunks(@RequestParam(defaultValue = "ALL") String category) {
        return knowledgeBase.getAllChunks(category);
    }

    @PostMapping("/query")
    public List<RagDtos.ChunkMatch> query(@Valid @RequestBody RagDtos.QueryRequest request) {
        return knowledgeBase.queryMatches(request.query(), request.category(),
                request.maxResults() != null ? request.maxResults() : 0, request.minScore());
    }

    @GetMapping("/stats")
    public RagDtos.Stats stats() {
        return stats(null, null);
    }

    /**
     * Re-embeds the whole corpus: expensive, and it briefly blocks searches while the index is
     * swapped. Restricted to administrators; it was open to every user before, guarded only by
     * a rate limit.
     */
    @PostMapping("/reindex")
    @PreAuthorize("hasRole('ADMIN')")
    public RagDtos.Stats reindex() {
        knowledgeBase.ingestKnowledgeBase();
        return stats("SUCCESS", "Knowledge base reindexed.");
    }

    private RagDtos.Stats stats(String status, String message) {
        List<RagDtos.Chunk> all = knowledgeBase.getAllChunks("ALL");
        AiProperties.Chunking chunking = properties.rag().chunking();
        return new RagDtos.Stats(
                status,
                message,
                all.size(),
                all.stream().filter(c -> "WORKOUT".equalsIgnoreCase(c.category())).count(),
                all.stream().filter(c -> "DIET".equalsIgnoreCase(c.category())).count(),
                all.stream().map(RagDtos.Chunk::source).distinct().sorted().toList(),
                "Markdown section split, then token-aware recursive split with overlap",
                chunking.maxSegmentTokens(),
                chunking.maxOverlapTokens(),
                "all-MiniLM-L6-v2",
                EMBEDDING_DIMENSION,
                "cosine (reported as LangChain4j relevance = (cosine + 1) / 2)",
                knowledgeBase.getConfiguredMinRelevance(),
                all.stream().mapToInt(RagDtos.Chunk::tokenCount).average().orElse(0),
                all.stream().mapToInt(RagDtos.Chunk::tokenCount).max().orElse(0));
    }
}
