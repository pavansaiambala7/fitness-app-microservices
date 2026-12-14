package com.fitness.aiservice.config;

import com.fitness.aiservice.rag.FitnessKnowledgeBaseService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Builds the vector index once the application context is ready.
 *
 * <p>This used to be a {@code @PostConstruct} method on the knowledge-base bean. That runs
 * while the context is still being built - other beans may not exist yet, and a failure there
 * aborts startup with a confusing bean-creation error. An {@link ApplicationRunner} runs after
 * the context is fully started but before the application reports itself ready (the readiness
 * probe flips to ACCEPTING_TRAFFIC only after all runners finish), so traffic is not routed
 * here before the index exists.
 */
@Component
public class KnowledgeBaseInitializer implements ApplicationRunner {

    private final FitnessKnowledgeBaseService knowledgeBase;

    public KnowledgeBaseInitializer(FitnessKnowledgeBaseService knowledgeBase) {
        this.knowledgeBase = knowledgeBase;
    }

    @Override
    public void run(ApplicationArguments args) {
        knowledgeBase.ingestKnowledgeBase();
    }
}
