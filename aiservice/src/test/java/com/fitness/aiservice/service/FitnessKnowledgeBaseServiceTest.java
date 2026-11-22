package com.fitness.aiservice.service;

import com.fitness.aiservice.dto.RagChunkMatchDTO;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.Tokenizer;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenizer;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end retrieval against the real embedding model and an in-memory store.
 * Slow enough to matter (the ONNX model loads once) but this is the only way to
 * catch the failures that matter in RAG: a filter that silently returns nothing,
 * a threshold that filters nothing, or an index that grows a duplicate on every
 * reindex.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FitnessKnowledgeBaseServiceTest {

    private FitnessKnowledgeBaseService knowledgeBase;
    private EmbeddingStore<TextSegment> store;

    @BeforeAll
    void setUp() {
        Tokenizer tokenizer = new HuggingFaceTokenizer();
        EmbeddingModel model = new AllMiniLmL6V2EmbeddingModel();

        UnstructuredChunkingService chunking = new UnstructuredChunkingService(tokenizer);
        ReflectionTestUtils.setField(chunking, "maxSegmentTokens", 180);
        ReflectionTestUtils.setField(chunking, "maxOverlapTokens", 36);
        ReflectionTestUtils.setField(chunking, "minChunkChars", 80);

        store = new InMemoryEmbeddingStore<>();
        knowledgeBase = new FitnessKnowledgeBaseService(chunking, model, store);
        ReflectionTestUtils.setField(knowledgeBase, "minRelevance", 0.65);
        ReflectionTestUtils.setField(knowledgeBase, "defaultMaxResults", 4);

        knowledgeBase.ingestKnowledgeBase();
    }

    @Test
    @DisplayName("Ingestion indexes both categories from the real corpus")
    void ingestsBothCategories() {
        assertThat(knowledgeBase.getIndexedChunkCount()).isPositive();
        assertThat(knowledgeBase.getAllChunks("WORKOUT")).isNotEmpty();
        assertThat(knowledgeBase.getAllChunks("DIET")).isNotEmpty();
    }

    @Test
    @DisplayName("Reindexing is idempotent - it replaces the index rather than duplicating it")
    void reindexDoesNotDuplicate() {
        int before = knowledgeBase.getIndexedChunkCount();

        knowledgeBase.ingestKnowledgeBase();
        knowledgeBase.ingestKnowledgeBase();

        assertThat(knowledgeBase.getIndexedChunkCount()).isEqualTo(before);

        // And the store itself holds no duplicates: a query cannot return the same
        // passage twice.
        List<RagChunkMatchDTO> matches =
                knowledgeBase.queryMatches("protein intake after training", "DIET", 5, 0.5);
        assertThat(matches).extracting(RagChunkMatchDTO::getText).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("A category filter returns only that category")
    void categoryFilterIsRespected() {
        List<RagChunkMatchDTO> diet =
                knowledgeBase.queryMatches("how much protein should I eat", "DIET", 4, 0.5);

        assertThat(diet).isNotEmpty();
        assertThat(diet).allSatisfy(m -> assertThat(m.getCategory()).isEqualTo("DIET"));
    }

    @Test
    @DisplayName("A category filter still returns results when the global top-k is all the other category")
    void categoryFilterDoesNotStarve() {
        // This is the regression the old post-filtering had: it retrieved the global
        // top-k then discarded non-matching categories, so a strongly workout-flavoured
        // query returned zero DIET chunks even though relevant ones were indexed.
        List<RagChunkMatchDTO> diet = knowledgeBase.queryMatches(
                "progressive overload hypertrophy training sets and reps", "DIET", 3, 0.5);

        assertThat(diet)
                .as("filter must search within the category, not filter after the fact")
                .isNotEmpty();
        assertThat(diet).allSatisfy(m -> assertThat(m.getCategory()).isEqualTo("DIET"));
    }

    @Test
    @DisplayName("maxResults is honoured")
    void respectsMaxResults() {
        assertThat(knowledgeBase.queryMatches("training", "ALL", 2, 0.5)).hasSizeLessThanOrEqualTo(2);
    }

    @Test
    @DisplayName("A relevant query outranks an unrelated one")
    void relevanceOrderingIsSane() {
        List<RagChunkMatchDTO> onTopic =
                knowledgeBase.queryMatches("sodium and electrolyte replacement after sweating", "DIET", 1, 0.5);
        List<RagChunkMatchDTO> offTopic =
                knowledgeBase.queryMatches("quarterly revenue forecast spreadsheet", "DIET", 1, 0.5);

        assertThat(onTopic).isNotEmpty();
        double onTopicScore = onTopic.get(0).getScore();

        if (!offTopic.isEmpty()) {
            assertThat(onTopicScore).isGreaterThan(offTopic.get(0).getScore());
        }
        assertThat(onTopicScore).isGreaterThan(0.6);
    }

    @Test
    @DisplayName("The default threshold rejects an unrelated query instead of returning noise")
    void defaultThresholdFiltersNoise() {
        // With the old default of 0.5 - which equals cosine 0 - this returned chunks
        // for literally any query, and that noise went straight into the LLM prompt.
        List<RagChunkMatchDTO> nonsense = knowledgeBase.queryMatches(
                "reticulating splines for quarterly invoice reconciliation", "ALL", 4, null);

        assertThat(nonsense).isEmpty();
    }

    @Test
    @DisplayName("Reported relevance and cosine similarity agree: relevance = (cosine + 1) / 2")
    void scoreConversionIsCorrect() {
        List<RagChunkMatchDTO> matches =
                knowledgeBase.queryMatches("post workout protein window", "DIET", 1, 0.5);

        assertThat(matches).isNotEmpty();
        RagChunkMatchDTO match = matches.get(0);
        assertThat(match.getCosineSimilarity())
                .isCloseTo(match.getScore() * 2 - 1, org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    @DisplayName("Blank and null queries return nothing instead of throwing")
    void blankQuery() {
        assertThat(knowledgeBase.queryMatches(null, "ALL", 4, null)).isEmpty();
        assertThat(knowledgeBase.queryMatches("  ", "ALL", 4, null)).isEmpty();
    }

    @Test
    @DisplayName("Unified context carries passages from both domains with their sources")
    void unifiedContextIsGroundedAndCited() {
        String context = knowledgeBase.retrieveUnifiedContext("RUNNING", 45, 500);

        assertThat(context).contains("EXERCISE SCIENCE", "SPORTS NUTRITION");
        assertThat(knowledgeBase.isContextGrounded(context)).isTrue();
        // Each line names its source file so the model can cite it.
        assertThat(context).contains(".md");
    }

    @Test
    @DisplayName("isContextGrounded reports false when nothing cleared the threshold")
    void ungroundedContextIsReported() {
        String empty = "=== EXERCISE SCIENCE & WORKOUT GUIDANCE ===\n"
                + "- No indexed passage met the relevance threshold for this activity.\n";

        assertThat(knowledgeBase.isContextGrounded(empty)).isFalse();
    }
}
