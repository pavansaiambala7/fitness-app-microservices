package com.fitness.aiservice.service;

import com.fitness.aiservice.dto.ChunkDTO;
import com.fitness.aiservice.dto.RagChunkMatchDTO;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Retrieval half of the RAG pipeline: ingests the chunked knowledge base into the
 * vector store and answers similarity queries against it.
 *
 * <h2>On the score threshold</h2>
 * LangChain4j reports <em>relevance</em>, not raw cosine similarity:
 * {@code relevance = (cosine + 1) / 2}. So a "minScore" of 0.50 - the value this
 * service used to default to - accepts everything with a cosine above <b>zero</b>,
 * i.e. it filters nothing at all and lets unrelated chunks into the prompt. For
 * all-MiniLM-L6-v2 on short queries, a cosine of ~0.3 is the practical floor for
 * topical relevance, which is a relevance of {@value #DEFAULT_MIN_RELEVANCE}.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FitnessKnowledgeBaseService {

    /** relevance 0.65 == cosine 0.30. See the class note above. */
    public static final double DEFAULT_MIN_RELEVANCE = 0.65;

    private static final String CATEGORY_KEY = "category";
    private static final String ALL = "ALL";

    private final UnstructuredChunkingService chunkingService;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;

    /** Mirror of what is in the store, so /rag/chunks can list without a vector query. */
    private final List<TextSegment> indexedSegments = new CopyOnWriteArrayList<>();

    @Value("${rag.retrieval.min-relevance:0.65}")
    private double minRelevance;

    @Value("${rag.retrieval.max-results:4}")
    private int defaultMaxResults;

    @PostConstruct
    public void init() {
        ingestKnowledgeBase();
    }

    /**
     * Rebuilds the index from the classpath knowledge base.
     *
     * <p>Clearing the store first is what makes this safe to call repeatedly. The
     * previous version cleared only the in-process mirror, so every call to
     * /rag/reindex added a second copy of every chunk to the vector store - which
     * then returned the same passage several times and crowded genuinely different
     * material out of the top-k.
     */
    public synchronized void ingestKnowledgeBase() {
        log.info("Rebuilding RAG index from classpath knowledge base");

        List<TextSegment> chunks = chunkingService.loadAndChunkAllKnowledgeDocuments();
        if (chunks.isEmpty()) {
            log.warn("No knowledge documents found on the classpath; using built-in fallback corpus");
            chunks = buildFallbackChunks();
        }

        try {
            embeddingStore.removeAll();
        } catch (UnsupportedOperationException e) {
            log.warn("Vector store does not support removeAll; reindex may leave duplicates behind");
        }
        indexedSegments.clear();

        try {
            // Batch embedding: one forward pass over all chunks rather than one call
            // per chunk. On the ONNX model this is roughly an order of magnitude
            // faster for a corpus this size.
            List<Embedding> embeddings = embeddingModel.embedAll(chunks).content();
            embeddingStore.addAll(embeddings, chunks);
            indexedSegments.addAll(chunks);
        } catch (Exception e) {
            log.error("Batch ingestion failed ({}), falling back to per-chunk embedding", e.getMessage());
            for (TextSegment segment : chunks) {
                try {
                    embeddingStore.add(embeddingModel.embed(segment).content(), segment);
                    indexedSegments.add(segment);
                } catch (Exception inner) {
                    log.error("Skipping chunk that could not be embedded: {}", inner.getMessage());
                }
            }
        }

        log.info("RAG index ready: {} chunks (WORKOUT: {}, DIET: {})",
                indexedSegments.size(), countCategory("WORKOUT"), countCategory("DIET"));
    }

    /**
     * Similarity search with the category constraint pushed into the store.
     *
     * <p>Filtering after retrieval - the previous approach - meant asking for four
     * DIET chunks returned nothing whenever the global top-k happened to be all
     * WORKOUT, even though matching DIET chunks existed. A metadata filter makes
     * the store search only the eligible subset, so top-k is top-k within the
     * category.
     */
    public List<RagChunkMatchDTO> queryMatches(String query, String categoryFilter, int maxResults, Double minScore) {
        if (query == null || query.isBlank()) {
            return Collections.emptyList();
        }

        int limit = maxResults > 0 ? maxResults : defaultMaxResults;
        double threshold = minScore != null && minScore > 0 ? minScore : minRelevance;

        try {
            Embedding queryEmbedding = embeddingModel.embed(query).content();

            EmbeddingSearchRequest.EmbeddingSearchRequestBuilder request = EmbeddingSearchRequest.builder()
                    .queryEmbedding(queryEmbedding)
                    .maxResults(limit)
                    .minScore(threshold);

            Filter filter = categoryFilter(categoryFilter);
            if (filter != null) {
                request.filter(filter);
            }

            List<EmbeddingMatch<TextSegment>> matches = embeddingStore.search(request.build()).matches();

            List<RagChunkMatchDTO> results = new ArrayList<>(matches.size());
            for (EmbeddingMatch<TextSegment> match : matches) {
                TextSegment segment = match.embedded();
                results.add(RagChunkMatchDTO.builder()
                        .text(segment.text())
                        .score(round3(match.score()))
                        .cosineSimilarity(round3(match.score() * 2 - 1))
                        .source(metaOr(segment, "source", "unknown"))
                        .document(metaOr(segment, "document", "unknown"))
                        .category(metaOr(segment, CATEGORY_KEY, "GENERAL"))
                        .section(metaOr(segment, "section", "Overview"))
                        .build());
            }

            if (results.isEmpty()) {
                log.debug("No chunk cleared relevance {} for query '{}' (category {})", threshold, query, categoryFilter);
            }
            return results;
        } catch (Exception e) {
            log.error("Vector search failed for query '{}': {}", query, e.getMessage());
            return Collections.emptyList();
        }
    }

    private Filter categoryFilter(String categoryFilter) {
        if (categoryFilter == null || categoryFilter.isBlank() || ALL.equalsIgnoreCase(categoryFilter)) {
            return null;
        }
        return MetadataFilterBuilder.metadataKey(CATEGORY_KEY).isEqualTo(categoryFilter.toUpperCase());
    }

    public String retrieveWorkoutContext(String query, int maxResults) {
        return formatAsContext(queryMatches(query, "WORKOUT", maxResults, null));
    }

    public String retrieveDietContext(String query, int maxResults) {
        return formatAsContext(queryMatches(query, "DIET", maxResults, null));
    }

    /**
     * Builds the grounding block for the coach prompt from both domains.
     *
     * <p>Each passage is labelled with its source and section so the model can cite
     * where a claim came from, and so a wrong answer can be traced back to the
     * chunk that caused it.
     */
    public String retrieveUnifiedContext(String activityType, Integer duration, Integer caloriesBurned) {
        String type = activityType != null ? activityType : "general exercise";
        int mins = duration != null ? duration : 30;
        int kcal = caloriesBurned != null ? caloriesBurned : 300;

        String workoutQuery = String.format(
                "%s training technique, pacing, intensity and progression for a %d minute session", type, mins);
        String dietQuery = String.format(
                "post workout nutrition, protein and carbohydrate intake and hydration after burning %d calories in %s",
                kcal, type);

        String workoutContext = retrieveWorkoutContext(workoutQuery, 3);
        String dietContext = retrieveDietContext(dietQuery, 3);

        StringBuilder sb = new StringBuilder();
        sb.append("=== EXERCISE SCIENCE & WORKOUT GUIDANCE ===\n");
        sb.append(workoutContext.isBlank()
                ? "- No indexed passage met the relevance threshold for this activity.\n"
                : workoutContext);
        sb.append("\n=== SPORTS NUTRITION & RECOVERY ===\n");
        sb.append(dietContext.isBlank()
                ? "- No indexed passage met the relevance threshold for this activity.\n"
                : dietContext);
        return sb.toString();
    }

    /** True when retrieval produced nothing, so callers can say so instead of implying grounding. */
    public boolean isContextGrounded(String context) {
        return context != null && !context.contains("No indexed passage met the relevance threshold");
    }

    public List<ChunkDTO> getAllChunks(String categoryFilter) {
        List<TextSegment> filtered = indexedSegments;
        if (categoryFilter != null && !categoryFilter.isBlank() && !ALL.equalsIgnoreCase(categoryFilter)) {
            filtered = indexedSegments.stream()
                    .filter(s -> categoryFilter.equalsIgnoreCase(metaOr(s, CATEGORY_KEY, "GENERAL")))
                    .collect(Collectors.toList());
        }
        return chunkingService.convertToDTOs(filtered);
    }

    public int getIndexedChunkCount() {
        return indexedSegments.size();
    }

    public double getConfiguredMinRelevance() {
        return minRelevance;
    }

    private String formatAsContext(List<RagChunkMatchDTO> matches) {
        if (matches.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (RagChunkMatchDTO match : matches) {
            sb.append(String.format("- [%s | %s | relevance %.2f] %s%n",
                    match.getCategory(),
                    match.getSource(),
                    match.getScore(),
                    match.getText().replace("\n", " ")));
        }
        return sb.toString();
    }

    private long countCategory(String category) {
        return indexedSegments.stream()
                .filter(s -> category.equalsIgnoreCase(metaOr(s, CATEGORY_KEY, "")))
                .count();
    }

    private String metaOr(TextSegment segment, String key, String fallback) {
        if (segment == null || segment.metadata() == null) {
            return fallback;
        }
        String value = segment.metadata().getString(key);
        return value != null ? value : fallback;
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private List<TextSegment> buildFallbackChunks() {
        String workoutDoc = """
                # Running and Strength Science
                ## Zone 2 Aerobic Base
                Zone 2 aerobic endurance running targets 60-70% of maximum heart rate and drives
                mitochondrial biogenesis, capillary density and fat oxidation.
                ## Progressive Overload
                Progressive overload requires adding volume or intensity week over week. Rest 90-120
                seconds between hypertrophy sets and 3-5 minutes between maximal strength sets.
                """;
        String dietDoc = """
                # Sports Nutrition and Hydration
                ## Daily Protein Target
                Target 1.6 to 2.2 g of protein per kg of bodyweight daily, distributed across 3-5 meals.
                ## Post-Workout Window
                Consume 25-35 g of fast-digesting protein with 0.5-1.0 g/kg of carbohydrate within 45
                minutes of finishing training.
                ## Hydration
                Drink 500 ml before training, 150-250 ml every 20 minutes during, and replace sodium
                and electrolytes afterwards.
                """;

        List<TextSegment> fallback = new ArrayList<>();
        fallback.addAll(chunkingService.chunkUnstructuredText(workoutDoc, "fallback_workouts.md", "WORKOUT"));
        fallback.addAll(chunkingService.chunkUnstructuredText(dietDoc, "fallback_diet.md", "DIET"));
        return fallback;
    }
}
