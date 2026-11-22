package com.fitness.aiservice.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.Tokenizer;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenizer;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.pgvector.PgVectorEmbeddingStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Vector-store wiring for the RAG pipeline.
 *
 * <p>Both the embedding model and the tokenizer are singletons on purpose. The
 * ONNX model weights are tens of megabytes and take seconds to load; constructing
 * one per call would dominate request latency. The <em>same</em> model must also
 * serve indexing and querying - embeddings from two different models are not
 * comparable, and mixing them returns nonsense rather than failing loudly.
 */
@Configuration
@Slf4j
public class EmbeddingConfig {

    /** all-MiniLM-L6-v2 produces 384-dimensional vectors. Must match the pgvector column. */
    public static final int EMBEDDING_DIMENSION = 384;

    @Value("${rag.vector-store.type:in-memory}")
    private String storeType;

    @Value("${rag.vector-store.pgvector.host:localhost}")
    private String pgHost;

    @Value("${rag.vector-store.pgvector.port:5433}")
    private int pgPort;

    @Value("${rag.vector-store.pgvector.database:fitness_vector_db}")
    private String pgDatabase;

    @Value("${rag.vector-store.pgvector.user:postgres}")
    private String pgUser;

    @Value("${rag.vector-store.pgvector.password:postgres}")
    private String pgPassword;

    @Value("${rag.vector-store.pgvector.table:fitness_knowledge_vectors}")
    private String pgTable;

    @Bean
    public EmbeddingModel embeddingModel() {
        log.info("Loading all-MiniLM-L6-v2 embedding model ({} dimensions)", EMBEDDING_DIMENSION);
        return new AllMiniLmL6V2EmbeddingModel();
    }

    /**
     * The same WordPiece tokenizer the embedding model uses internally. Chunk sizes
     * are measured with it so a chunk can never exceed the model's 256-token
     * window - past that limit the model truncates silently and the tail of the
     * chunk is simply absent from its vector.
     */
    @Bean
    public Tokenizer embeddingTokenizer() {
        return new HuggingFaceTokenizer();
    }

    @Bean
    public EmbeddingStore<TextSegment> embeddingStore() {
        if (!"pgvector".equalsIgnoreCase(storeType)) {
            log.info("RAG vector store: in-memory (set rag.vector-store.type=pgvector to persist)");
            return new InMemoryEmbeddingStore<>();
        }

        try {
            log.info("RAG vector store: pgvector at {}:{}/{} table {}", pgHost, pgPort, pgDatabase, pgTable);
            return PgVectorEmbeddingStore.builder()
                    .host(pgHost)
                    .port(pgPort)
                    .database(pgDatabase)
                    .user(pgUser)
                    .password(pgPassword)
                    .table(pgTable)
                    .dimension(EMBEDDING_DIMENSION)
                    // Creates the table and the `vector` extension if they are absent.
                    .createTable(true)
                    // Without an index pgvector does an exact sequential scan. That is
                    // correct and fast for a few hundred chunks, and avoids the recall
                    // loss an approximate index causes on a small corpus. Revisit above
                    // roughly ten thousand chunks.
                    .useIndex(false)
                    .build();
        } catch (Exception e) {
            // A vector store that cannot be reached must not stop the service from
            // booting - retrieval degrades to in-memory and is rebuilt on startup.
            log.warn("pgvector unavailable ({}), falling back to in-memory vector store", e.getMessage());
            return new InMemoryEmbeddingStore<>();
        }
    }
}
