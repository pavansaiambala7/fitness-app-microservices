package com.fitness.aiservice.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.aiservice.client.UserProfileClient;
import com.fitness.aiservice.gemini.GeminiClient;
import com.fitness.aiservice.rag.FitnessKnowledgeBaseService;
import com.fitness.aiservice.rag.UnstructuredChunkingService;
import com.fitness.common.autoconfigure.ServiceClientAutoConfiguration.ServiceClientFactory;
import com.fitness.common.concurrency.ContextCopyingTaskDecorator;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.Tokenizer;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenizer;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.pgvector.PgVectorEmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Wiring by Java configuration. The RAG and Gemini classes carry no Spring annotations; they
 * are plain objects whose dependencies are passed to their constructors here. That keeps them
 * trivially unit-testable ({@code new FitnessKnowledgeBaseService(...)}) and makes the whole
 * object graph readable in one file.
 */
@Configuration
@EnableJpaAuditing
@EnableConfigurationProperties(AiProperties.class)
public class AppConfig {

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);
    /** all-MiniLM-L6-v2 produces 384-dimensional vectors; the pgvector column must match. */
    private static final int EMBEDDING_DIMENSION = 384;

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }

    /** Small, bounded pool for chunking documents in parallel at startup and on reindex. */
    @Bean(name = "ragExecutor")
    public ThreadPoolTaskExecutor ragExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("rag-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setTaskDecorator(new ContextCopyingTaskDecorator());
        return executor;
    }

    // ------------------------------------------------------------------- embeddings

    /** Singleton: the ONNX weights take seconds to load. Indexing and querying must share it. */
    @Bean
    public EmbeddingModel embeddingModel() {
        return new AllMiniLmL6V2EmbeddingModel();
    }

    /** The embedding model's own WordPiece tokenizer, so chunk sizes are measured in its tokens. */
    @Bean
    public Tokenizer embeddingTokenizer() {
        return new HuggingFaceTokenizer();
    }

    /**
     * Exactly one of these two store beans exists, decided by one property - conditional
     * configuration. {@code matchIfMissing} makes in-memory the default.
     */
    @Bean
    @ConditionalOnProperty(name = "fitness.ai.rag.vector-store.type", havingValue = "in-memory", matchIfMissing = true)
    public EmbeddingStore<TextSegment> inMemoryEmbeddingStore() {
        log.info("RAG vector store: in-memory (re-embedded on every start)");
        return new InMemoryEmbeddingStore<>();
    }

    @Bean
    @ConditionalOnProperty(name = "fitness.ai.rag.vector-store.type", havingValue = "pgvector")
    public EmbeddingStore<TextSegment> pgVectorEmbeddingStore(AiProperties properties) {
        AiProperties.Pgvector pg = properties.rag().vectorStore().pgvector();
        try {
            log.info("RAG vector store: pgvector at {}:{}/{} table {}", pg.host(), pg.port(), pg.database(), pg.table());
            return PgVectorEmbeddingStore.builder()
                    .host(pg.host()).port(pg.port()).database(pg.database())
                    .user(pg.user()).password(pg.password()).table(pg.table())
                    .dimension(EMBEDDING_DIMENSION)
                    .createTable(true)
                    // Exact scan: correct and fast for a few hundred chunks, with no recall loss.
                    .useIndex(false)
                    .build();
        } catch (RuntimeException e) {
            // An unreachable vector database must not stop the service from booting.
            log.warn("pgvector unavailable ({}); falling back to the in-memory store", e.getMessage());
            return new InMemoryEmbeddingStore<>();
        }
    }

    @Bean
    public UnstructuredChunkingService unstructuredChunkingService(Tokenizer tokenizer, AiProperties properties,
                                                                   @Qualifier("ragExecutor") Executor ragExecutor) {
        return new UnstructuredChunkingService(tokenizer, properties.rag().chunking(), ragExecutor);
    }

    @Bean
    public FitnessKnowledgeBaseService fitnessKnowledgeBaseService(UnstructuredChunkingService chunking,
                                                                   EmbeddingModel embeddingModel,
                                                                   EmbeddingStore<TextSegment> store,
                                                                   AiProperties properties) {
        return new FitnessKnowledgeBaseService(chunking, embeddingModel, store, properties.rag().retrieval());
    }

    // ----------------------------------------------------------------- outbound HTTP

    /**
     * A separate client for the public internet: longer connect timeout than internal calls,
     * and HTTP/2 (the JDK default), which Google's endpoint speaks.
     */
    @Bean
    public GeminiClient geminiClient(ObjectMapper objectMapper, AiProperties properties) {
        HttpClient internet = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        if (!properties.gemini().configured()) {
            log.warn("GEMINI_API_KEY is not set: recommendations will use the retrieval fallback");
        }
        return new GeminiClient(internet, objectMapper, properties.gemini());
    }

    /** A service token, timeouts and a circuit breaker, all from the shared factory. */
    @Bean
    public UserProfileClient userProfileClient(ServiceClientFactory clients) {
        return new UserProfileClient(clients.create("USER-SERVICE"));
    }
}
