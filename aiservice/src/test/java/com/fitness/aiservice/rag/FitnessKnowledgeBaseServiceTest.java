package com.fitness.aiservice.rag;

import com.fitness.aiservice.config.AiProperties;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenizer;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

/**
 * Retrieval against the real embedding model and an in-memory store. Slow enough to matter (the
 * ONNX model loads once per class) but the only way to catch the failures that matter in RAG: a
 * filter that silently returns nothing, a threshold that filters nothing, a reindex that
 * duplicates the index or empties it under a running search.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FitnessKnowledgeBaseServiceTest {

    private FitnessKnowledgeBaseService knowledgeBase;

    @BeforeAll
    void setUp() {
        EmbeddingModel model = new AllMiniLmL6V2EmbeddingModel();
        UnstructuredChunkingService chunking = new UnstructuredChunkingService(new HuggingFaceTokenizer(),
                new AiProperties.Chunking(180, 36, 80), Runnable::run);
        knowledgeBase = new FitnessKnowledgeBaseService(chunking, model, new InMemoryEmbeddingStore<TextSegment>(),
                new AiProperties.Retrieval(0.65, 4));
        knowledgeBase.ingestKnowledgeBase();
    }

    @Test
    @DisplayName("Ingestion indexes both categories")
    void ingestsBothCategories() {
        assertThat(knowledgeBase.getIndexedChunkCount()).isPositive();
        assertThat(knowledgeBase.getAllChunks("WORKOUT")).isNotEmpty();
        assertThat(knowledgeBase.getAllChunks("DIET")).isNotEmpty();
    }

    @Test
    @DisplayName("Reindexing replaces the index rather than duplicating it")
    void reindexDoesNotDuplicate() {
        int before = knowledgeBase.getIndexedChunkCount();
        knowledgeBase.ingestKnowledgeBase();
        knowledgeBase.ingestKnowledgeBase();

        assertThat(knowledgeBase.getIndexedChunkCount()).isEqualTo(before);
        assertThat(knowledgeBase.queryMatches("protein intake after training", "DIET", 5, 0.5))
                .extracting(RagDtos.ChunkMatch::text).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("Searches running during a reindex never see an empty or half-built index")
    void reindexIsInvisibleToConcurrentSearches() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        AtomicBoolean reindexing = new AtomicBoolean(true);
        AtomicInteger emptyResults = new AtomicInteger();
        AtomicInteger searches = new AtomicInteger();
        CountDownLatch searchersStarted = new CountDownLatch(3);
        try {
            for (int i = 0; i < 3; i++) {
                pool.submit(() -> {
                    searchersStarted.countDown();
                    while (reindexing.get()) {
                        if (knowledgeBase.queryMatches("sodium and electrolyte replacement after sweating",
                                "DIET", 2, 0.5).isEmpty()) {
                            emptyResults.incrementAndGet();
                        }
                        searches.incrementAndGet();
                    }
                    return null;
                });
            }
            searchersStarted.await();
            Future<?> reindexer = pool.submit(() -> {
                for (int i = 0; i < 3; i++) {
                    knowledgeBase.ingestKnowledgeBase();
                }
                reindexing.set(false);
            });
            reindexer.get(2, TimeUnit.MINUTES);
        } finally {
            reindexing.set(false);
            pool.shutdown();
            assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(searches.get()).isPositive();
        assertThat(emptyResults).as("searches that hit a cleared index").hasValue(0);
    }

    @Test
    @DisplayName("A category filter returns only that category, even when the global top-k is the other one")
    void categoryFilter() {
        assertThat(knowledgeBase.queryMatches("how much protein should I eat", "DIET", 4, 0.5))
                .isNotEmpty().allSatisfy(m -> assertThat(m.category()).isEqualTo("DIET"));
        assertThat(knowledgeBase.queryMatches("progressive overload hypertrophy training sets and reps", "DIET", 3, 0.5))
                .as("the filter searches within the category, not after the fact")
                .isNotEmpty().allSatisfy(m -> assertThat(m.category()).isEqualTo("DIET"));
    }

    @Test
    @DisplayName("maxResults is honoured; blank queries return nothing")
    void limits() {
        assertThat(knowledgeBase.queryMatches("training", "ALL", 2, 0.5)).hasSizeLessThanOrEqualTo(2);
        assertThat(knowledgeBase.queryMatches(null, "ALL", 4, null)).isEmpty();
        assertThat(knowledgeBase.queryMatches("  ", "ALL", 4, null)).isEmpty();
    }

    @Test
    @DisplayName("The default threshold rejects an unrelated query instead of returning noise")
    void defaultThresholdFiltersNoise() {
        assertThat(knowledgeBase.queryMatches("reticulating splines for quarterly invoice reconciliation",
                "ALL", 4, null)).isEmpty();
    }

    @Test
    @DisplayName("Relevance and cosine agree: relevance = (cosine + 1) / 2")
    void scoreConversion() {
        List<RagDtos.ChunkMatch> matches = knowledgeBase.queryMatches("post workout protein window", "DIET", 1, 0.5);
        assertThat(matches).isNotEmpty();
        assertThat(matches.get(0).cosineSimilarity()).isCloseTo(matches.get(0).score() * 2 - 1, offset(0.01));
        assertThat(matches.get(0).score()).isGreaterThan(0.6);
    }

    @Test
    @DisplayName("Unified context carries cited passages from both domains")
    void unifiedContext() {
        String context = knowledgeBase.retrieveUnifiedContext("RUNNING", 45, 500);

        assertThat(context).contains("EXERCISE SCIENCE", "SPORTS NUTRITION", ".md");
        assertThat(knowledgeBase.isContextGrounded(context)).isTrue();
        assertThat(knowledgeBase.isContextGrounded(FitnessKnowledgeBaseService.NO_MATCH)).isFalse();
    }
}
