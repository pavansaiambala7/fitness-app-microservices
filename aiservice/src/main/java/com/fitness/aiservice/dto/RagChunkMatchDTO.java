package com.fitness.aiservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagChunkMatchDTO {
    private String text;
    /** LangChain4j relevance in [0,1], where 0.5 corresponds to a cosine similarity of 0. */
    private double score;
    /** The underlying cosine similarity in [-1,1], exposed so thresholds can be tuned. */
    private double cosineSimilarity;
    private String source;
    private String document;
    private String category;
    private String section;
}
