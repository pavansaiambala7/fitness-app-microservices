package com.fitness.aiservice.recommendation.model;

/**
 * Provenance, shown in the UI so deterministic formula output is never presented as if a
 * language model wrote it.
 */
public enum GeneratedBy {
    GEMINI_RAG, RETRIEVAL_FALLBACK
}
