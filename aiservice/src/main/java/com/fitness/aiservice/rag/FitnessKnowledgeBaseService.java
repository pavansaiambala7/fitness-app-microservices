package com.fitness.aiservice.rag;

import com.fitness.aiservice.config.AiProperties;
import com.fitness.common.logging.LogExecutionTime;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Retrieval half of the RAG pipeline: builds the vector index and answers similarity queries.
 *
 * <h2>Concurrency: a read-write lock</h2>
 * The old reindex cleared the store and then refilled it, while searches kept running against
 * it - a query arriving in between found an empty or half-built index and fed the model
 * nothing. Searches are frequent and may overlap freely; a reindex is rare and must be
 * exclusive. That is precisely a {@link ReentrantReadWriteLock}: any number of threads hold
 * the read lock together, the write lock waits for them to finish and then excludes everyone.
 *
 * <p>The expensive part of a reindex - reading, chunking and embedding the corpus - runs
 * <em>before</em> taking the write lock, so searches are blocked only for the short swap, not
 * for the seconds the embedding takes.
 *
 * <h2>On the score threshold</h2>
 * LangChain4j reports relevance, not cosine: {@code relevance = (cosine + 1) / 2}. A minimum of
 * 0.5 therefore means cosine 0 and filters nothing; the default 0.65 is cosine 0.30.
 */
@LogExecutionTime(thresholdMillis = 3000)
public class FitnessKnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(FitnessKnowledgeBaseService.class);
    private static final String CATEGORY_KEY = "category";
    private static final String ALL = "ALL";
    static final String NO_MATCH = "- No indexed passage met the relevance threshold for this activity.";

    private final UnstructuredChunkingService chunkingService;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final AiProperties.Retrieval retrieval;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Lock readLock = lock.readLock();
    private final Lock writeLock = lock.writeLock();

    /** Mirror of the store's contents for listing. Replaced wholesale under the write lock. */
    private List<TextSegment> indexed = List.of();

    public FitnessKnowledgeBaseService(UnstructuredChunkingService chunkingService, EmbeddingModel embeddingModel,
                                       EmbeddingStore<TextSegment> embeddingStore, AiProperties.Retrieval retrieval) {
        this.chunkingService = chunkingService;
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.retrieval = retrieval;
    }

    /**
     * Rebuilds the index. Idempotent: the store is cleared before refilling, so repeated
     * calls never accumulate duplicate vectors that crowd distinct passages out of the top-k.
     */
    public int ingestKnowledgeBase() {
        List<TextSegment> chunks = chunkingService.loadAndChunkAllKnowledgeDocuments();
        if (chunks.isEmpty()) {
            log.warn("No knowledge documents found; the index will be empty");
        }
        // One batched forward pass; the in-process model parallelises it internally.
        List<Embedding> embeddings = chunks.isEmpty() ? List.of() : embeddingModel.embedAll(chunks).content();

        writeLock.lock();
        try {
            embeddingStore.removeAll();
            if (!chunks.isEmpty()) {
                embeddingStore.addAll(embeddings, chunks);
            }
            indexed = List.copyOf(chunks);
        } finally {
            writeLock.unlock(); // always in finally: a lock leaked by an exception is held forever
        }
        log.info("RAG index ready: {} chunks (WORKOUT {}, DIET {})", chunks.size(),
                countCategory(chunks, "WORKOUT"), countCategory(chunks, "DIET"));
        return chunks.size();
    }

    /**
     * Similarity search with the category pushed into the store as a metadata filter, so
     * "top 4 DIET chunks" searches the DIET subset rather than filtering a global top-4
     * afterwards (which returns nothing whenever the global top-4 is all WORKOUT).
     */
    public List<RagDtos.ChunkMatch> queryMatches(String query, String category, int maxResults, Double minScore) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        int limit = maxResults > 0 ? maxResults : retrieval.maxResults();
        double threshold = minScore != null && minScore > 0 ? minScore : retrieval.minRelevance();

        // Embedding the query needs no lock: it does not touch the store.
        Embedding queryEmbedding = embeddingModel.embed(query).content();
        EmbeddingSearchRequest.EmbeddingSearchRequestBuilder request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(limit)
                .minScore(threshold);
        Filter filter = categoryFilter(category);
        if (filter != null) {
            request.filter(filter);
        }

        List<EmbeddingMatch<TextSegment>> matches;
        readLock.lock();
        try {
            matches = embeddingStore.search(request.build()).matches();
        } finally {
            readLock.unlock();
        }
        return matches.stream().map(FitnessKnowledgeBaseService::toMatch).toList();
    }

    /**
     * The grounding block for the coach prompt, from both domains. Each passage names its
     * source so the model can cite it and a wrong answer can be traced to its chunk.
     */
    public String retrieveUnifiedContext(String activityType, int durationMinutes, int caloriesBurned) {
        String type = activityType != null ? activityType : "general exercise";
        String workout = formatAsContext(queryMatches(
                "%s training technique, pacing, intensity and progression for a %d minute session"
                        .formatted(type, durationMinutes), "WORKOUT", 3, null));
        String diet = formatAsContext(queryMatches(
                "post workout nutrition, protein and carbohydrate intake and hydration after burning %d calories in %s"
                        .formatted(caloriesBurned, type), "DIET", 3, null));

        return "=== EXERCISE SCIENCE & WORKOUT GUIDANCE ===\n"
                + (workout.isBlank() ? NO_MATCH + "\n" : workout)
                + "\n=== SPORTS NUTRITION & RECOVERY ===\n"
                + (diet.isBlank() ? NO_MATCH + "\n" : diet);
    }

    /** False when retrieval produced nothing, so callers can say so instead of implying grounding. */
    public boolean isContextGrounded(String context) {
        return context != null && !context.contains(NO_MATCH);
    }

    public List<RagDtos.Chunk> getAllChunks(String category) {
        List<TextSegment> snapshot;
        readLock.lock();
        try {
            snapshot = indexed; // an immutable list: safe to use after releasing the lock
        } finally {
            readLock.unlock();
        }
        boolean all = category == null || category.isBlank() || ALL.equalsIgnoreCase(category);
        List<TextSegment> filtered = all ? snapshot : snapshot.stream()
                .filter(segment -> category.equalsIgnoreCase(segment.metadata().getString(CATEGORY_KEY)))
                .toList();
        return chunkingService.toChunks(filtered);
    }

    public int getIndexedChunkCount() {
        readLock.lock();
        try {
            return indexed.size();
        } finally {
            readLock.unlock();
        }
    }

    public double getConfiguredMinRelevance() {
        return retrieval.minRelevance();
    }

    private static Filter categoryFilter(String category) {
        if (category == null || category.isBlank() || ALL.equalsIgnoreCase(category)) {
            return null;
        }
        return MetadataFilterBuilder.metadataKey(CATEGORY_KEY).isEqualTo(category.toUpperCase(Locale.ROOT));
    }

    private static RagDtos.ChunkMatch toMatch(EmbeddingMatch<TextSegment> match) {
        TextSegment segment = match.embedded();
        return new RagDtos.ChunkMatch(
                segment.text(),
                round3(match.score()),
                round3(match.score() * 2 - 1),
                metaOr(segment, "source", "unknown"),
                metaOr(segment, "document", "unknown"),
                metaOr(segment, CATEGORY_KEY, "GENERAL"),
                metaOr(segment, "section", "Overview"));
    }

    private static String formatAsContext(List<RagDtos.ChunkMatch> matches) {
        StringBuilder sb = new StringBuilder();
        for (RagDtos.ChunkMatch match : matches) {
            sb.append("- [%s | %s | relevance %.2f] %s%n".formatted(
                    match.category(), match.source(), match.score(), match.text().replace("\n", " ")));
        }
        return sb.toString();
    }

    private static long countCategory(List<TextSegment> chunks, String category) {
        return chunks.stream().filter(s -> category.equalsIgnoreCase(s.metadata().getString(CATEGORY_KEY))).count();
    }

    private static String metaOr(TextSegment segment, String key, String fallback) {
        String value = segment.metadata().getString(key);
        return value != null ? value : fallback;
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
