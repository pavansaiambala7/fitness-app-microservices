package com.fitness.aiservice.rag;

import com.fitness.aiservice.config.AiProperties;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.Tokenizer;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chunking fails quietly: a chunk spanning two topics, or overflowing the model's token window,
 * produces a wrong vector with no error anywhere. These tests pin the properties that matter.
 *
 * <p>The service gets its settings through the constructor, so the test just builds them - no
 * reflection into private fields.
 */
class UnstructuredChunkingServiceTest {

    private static final int MODEL_TOKEN_LIMIT = 256;
    private static final AiProperties.Chunking SETTINGS = new AiProperties.Chunking(180, 36, 80);

    private static final String DOC = """
            # Sports Nutrition Handbook

            ## Protein Requirements
            Dietary protein supplies the essential amino acids, particularly leucine, that
            trigger the mTOR pathway and drive muscle protein synthesis. Strength athletes
            should target 1.6 to 2.2 grams of protein per kilogram of bodyweight each day,
            distributed across three to five meals rather than concentrated in one sitting.
            Spreading intake this way keeps synthesis elevated for longer across the day.

            ## Hydration and Electrolytes
            Heavy sweating depletes the plasma electrolytes needed for neuromuscular
            transmission. Sodium is the primary cation lost in sweat, at roughly 800 to 1500
            milligrams per litre. Potassium maintains cell membrane potential, and magnesium
            glycinate taken before sleep reduces cramping and improves sleep quality.
            """;

    private Tokenizer tokenizer;
    private UnstructuredChunkingService service;

    @BeforeEach
    void setUp() {
        tokenizer = new HuggingFaceTokenizer();
        // Runnable::run is an Executor that runs each task on the calling thread.
        service = new UnstructuredChunkingService(tokenizer, SETTINGS, Runnable::run);
    }

    @Test
    @DisplayName("No chunk exceeds the embedding model's token window")
    void chunksFitTheEmbeddingWindow() {
        assertThat(service.chunkUnstructuredText(DOC, "nutrition.md", "DIET")).isNotEmpty()
                .allSatisfy(chunk -> assertThat(tokenizer.estimateTokenCountInText(chunk.text()))
                        .isLessThanOrEqualTo(MODEL_TOKEN_LIMIT));
    }

    @Test
    @DisplayName("Chunks are split on headings, so one chunk never spans two sections")
    void chunksDoNotSpanSections() {
        List<TextSegment> chunks = service.chunkUnstructuredText(DOC, "nutrition.md", "DIET");

        assertThat(chunks).allSatisfy(chunk -> {
            String section = chunk.metadata().getString("section");
            if ("Protein Requirements".equals(section)) {
                assertThat(chunk.text()).doesNotContain("Sodium is the primary cation");
            }
            if ("Hydration and Electrolytes".equals(section)) {
                assertThat(chunk.text()).doesNotContain("mTOR pathway");
            }
        });
        assertThat(chunks).extracting(c -> c.metadata().getString("section"))
                .contains("Protein Requirements", "Hydration and Electrolytes");
    }

    @Test
    @DisplayName("Each chunk is prefixed with its document and section")
    void chunksCarryABreadcrumb() {
        assertThat(service.chunkUnstructuredText(DOC, "nutrition.md", "DIET"))
                .allSatisfy(chunk -> assertThat(chunk.text()).startsWith("Sports Nutrition Handbook > "));
    }

    @Test
    @DisplayName("Metadata carries everything retrieval and filtering need")
    void metadataIsComplete() {
        List<TextSegment> chunks = service.chunkUnstructuredText(DOC, "nutrition.md", "DIET");
        TextSegment first = chunks.get(0);

        assertThat(first.metadata().getString("category")).isEqualTo("DIET");
        assertThat(first.metadata().getString("source")).isEqualTo("nutrition.md");
        assertThat(first.metadata().getString("document")).isEqualTo("Sports Nutrition Handbook");
        assertThat(first.metadata().getInteger("chunk_index")).isZero();
        assertThat(first.metadata().getInteger("total_chunks")).isEqualTo(chunks.size());
        assertThat(first.metadata().getString("content_hash")).hasSize(64);
        assertThat(first.metadata().getInteger("token_count")).isPositive();
    }

    @Test
    @DisplayName("chunk_index is unique and contiguous across the whole document")
    void chunkIndicesAreContiguous() {
        List<Integer> indices = service.chunkUnstructuredText(DOC, "nutrition.md", "DIET").stream()
                .map(c -> c.metadata().getInteger("chunk_index"))
                .toList();
        for (int i = 0; i < indices.size(); i++) {
            assertThat(indices.get(i)).isEqualTo(i);
        }
    }

    @Test
    @DisplayName("The category comes from the folder under knowledge/, not the whole path")
    void categoryComesFromKnowledgeSubfolder() {
        assertThat(service.determineCategory(new ClassPathResource("knowledge/diet/peri_workout_nutrition.md"),
                "peri_workout_nutrition.md")).isEqualTo("DIET");
        assertThat(service.determineCategory(new ClassPathResource("knowledge/workouts/strength_and_hypertrophy.md"),
                "strength_and_hypertrophy.md")).isEqualTo("WORKOUT");
    }

    @Test
    @DisplayName("Fragments too short to carry information are dropped; empty input yields nothing")
    void tinyAndEmpty() {
        assertThat(service.chunkUnstructuredText("# Tiny\n## A\nok\n## B\nalso short\n", "tiny.md", "GENERAL")).isEmpty();
        assertThat(service.chunkUnstructuredText(null, "x.md", "DIET")).isEmpty();
        assertThat(service.chunkUnstructuredText("   ", "x.md", "DIET")).isEmpty();
    }

    @Test
    @DisplayName("Content before the first heading is kept")
    void preambleIsRetained() {
        String withPreamble = """
                This preamble sits before any heading and still contains guidance that must
                survive chunking, because losing it would silently drop the opening of every
                document that starts with a paragraph rather than a title.

                ## First Section
                Section content that is long enough to clear the minimum chunk size filter
                applied during the splitting pass of the ingestion pipeline.
                """;
        assertThat(service.chunkUnstructuredText(withPreamble, "p.md", "GENERAL"))
                .anySatisfy(c -> assertThat(c.text()).contains("This preamble sits before any heading"));
    }

    @Test
    @DisplayName("The real corpus chunks cleanly, and parallel chunking gives the same result as sequential")
    void realCorpusParallelMatchesSequential() {
        List<TextSegment> sequential = service.loadAndChunkAllKnowledgeDocuments();

        var pool = Executors.newFixedThreadPool(4);
        try {
            List<TextSegment> parallel = new UnstructuredChunkingService(tokenizer, SETTINGS, pool)
                    .loadAndChunkAllKnowledgeDocuments();
            assertThat(parallel).extracting(TextSegment::text)
                    .containsExactlyElementsOf(sequential.stream().map(TextSegment::text).toList());
        } finally {
            pool.shutdown();
        }

        assertThat(sequential).extracting(c -> c.metadata().getString("category")).contains("DIET", "WORKOUT");
        assertThat(service.toChunks(sequential)).hasSameSizeAs(sequential)
                .allSatisfy(chunk -> assertThat(chunk.tokenCount()).isPositive().isLessThanOrEqualTo(MODEL_TOKEN_LIMIT));
    }
}
