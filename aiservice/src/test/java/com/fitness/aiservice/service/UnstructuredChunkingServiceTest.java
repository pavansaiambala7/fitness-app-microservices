package com.fitness.aiservice.service;

import com.fitness.aiservice.dto.ChunkDTO;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.Tokenizer;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chunking is the part of a RAG pipeline that fails quietly: a chunk that spans
 * two topics, or one that overflows the embedding model's token window, produces
 * a vector that is simply wrong with no error anywhere. These tests pin the
 * properties that matter.
 */
class UnstructuredChunkingServiceTest {

    /** all-MiniLM-L6-v2 truncates input beyond this many WordPiece tokens. */
    private static final int MODEL_TOKEN_LIMIT = 256;

    private UnstructuredChunkingService service;
    private Tokenizer tokenizer;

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

    @BeforeEach
    void setUp() {
        tokenizer = new HuggingFaceTokenizer();
        service = new UnstructuredChunkingService(tokenizer);
        ReflectionTestUtils.setField(service, "maxSegmentTokens", 180);
        ReflectionTestUtils.setField(service, "maxOverlapTokens", 36);
        ReflectionTestUtils.setField(service, "minChunkChars", 80);
    }

    @Test
    @DisplayName("No chunk exceeds the embedding model's token window")
    void chunksFitTheEmbeddingWindow() {
        List<TextSegment> chunks = service.chunkUnstructuredText(DOC, "nutrition.md", "DIET");

        assertThat(chunks).isNotEmpty();
        for (TextSegment chunk : chunks) {
            assertThat(tokenizer.estimateTokenCountInText(chunk.text()))
                    .as("chunk must fit in the %d-token window: %s", MODEL_TOKEN_LIMIT, chunk.text())
                    .isLessThanOrEqualTo(MODEL_TOKEN_LIMIT);
        }
    }

    @Test
    @DisplayName("Chunks are split on markdown headings, so one chunk never spans two sections")
    void chunksDoNotSpanSections() {
        List<TextSegment> chunks = service.chunkUnstructuredText(DOC, "nutrition.md", "DIET");

        // Every chunk carries exactly one section, and its body belongs to that section.
        assertThat(chunks).allSatisfy(chunk -> {
            String section = chunk.metadata().getString("section");
            assertThat(section).isNotNull();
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
    @DisplayName("Each chunk is prefixed with its document and section for retrieval context")
    void chunksCarryABreadcrumb() {
        List<TextSegment> chunks = service.chunkUnstructuredText(DOC, "nutrition.md", "DIET");

        assertThat(chunks).allSatisfy(chunk ->
                assertThat(chunk.text()).startsWith("Sports Nutrition Handbook > "));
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
        List<TextSegment> chunks = service.chunkUnstructuredText(DOC, "nutrition.md", "DIET");

        // The earlier implementation restarted the index per section, so several
        // chunks in one document shared an id.
        List<Integer> indices = chunks.stream()
                .map(c -> c.metadata().getInteger("chunk_index"))
                .toList();

        assertThat(indices).doesNotHaveDuplicates();
        for (int i = 0; i < indices.size(); i++) {
            assertThat(indices.get(i)).isEqualTo(i);
        }
    }

    @Test
    @DisplayName("The category comes from the folder under knowledge/, not the whole path")
    void categoryComesFromKnowledgeSubfolder() {
        // A checkout living under a path containing "diet" used to misclassify every
        // document, because the matcher ran over the absolute URI.
        Resource dietFile = new ClassPathResource("knowledge/diet/peri_workout_nutrition.md");
        Resource workoutFile = new ClassPathResource("knowledge/workouts/strength_and_hypertrophy.md");

        assertThat(service.determineCategory(dietFile, "peri_workout_nutrition.md")).isEqualTo("DIET");
        assertThat(service.determineCategory(workoutFile, "strength_and_hypertrophy.md")).isEqualTo("WORKOUT");
    }

    @Test
    @DisplayName("Fragments too short to carry information are dropped")
    void tinyFragmentsAreDropped() {
        String sparse = """
                # Tiny
                ## A
                ok
                ## B
                also short
                """;

        assertThat(service.chunkUnstructuredText(sparse, "tiny.md", "GENERAL")).isEmpty();
    }

    @Test
    @DisplayName("Empty and null input yield no chunks rather than throwing")
    void emptyInput() {
        assertThat(service.chunkUnstructuredText(null, "x.md", "DIET")).isEmpty();
        assertThat(service.chunkUnstructuredText("   ", "x.md", "DIET")).isEmpty();
    }

    @Test
    @DisplayName("Content before the first heading is kept, not discarded")
    void preambleIsRetained() {
        String withPreamble = """
                This preamble sits before any heading and still contains guidance that must
                survive chunking, because losing it would silently drop the opening of every
                document that starts with a paragraph rather than a title.

                ## First Section
                Section content that is long enough to clear the minimum chunk size filter
                applied during the splitting pass of the ingestion pipeline.
                """;

        List<TextSegment> chunks = service.chunkUnstructuredText(withPreamble, "p.md", "GENERAL");

        assertThat(chunks).anySatisfy(c -> assertThat(c.text()).contains("This preamble sits before any heading"));
    }

    @Test
    @DisplayName("The real knowledge base on the classpath chunks cleanly")
    void realCorpusChunks() {
        List<TextSegment> chunks = service.loadAndChunkAllKnowledgeDocuments();

        assertThat(chunks).isNotEmpty();
        assertThat(chunks).extracting(c -> c.metadata().getString("category"))
                .contains("DIET", "WORKOUT");

        // Nothing overflows the model window.
        assertThat(chunks).allSatisfy(c ->
                assertThat(tokenizer.estimateTokenCountInText(c.text())).isLessThanOrEqualTo(MODEL_TOKEN_LIMIT));

        List<ChunkDTO> dtos = service.convertToDTOs(chunks);
        assertThat(dtos).hasSameSizeAs(chunks);
        assertThat(dtos).allSatisfy(d -> {
            assertThat(d.getTokenCount()).isPositive();
            assertThat(d.getSource()).isNotBlank();
            assertThat(d.getSection()).isNotBlank();
        });
    }
}
