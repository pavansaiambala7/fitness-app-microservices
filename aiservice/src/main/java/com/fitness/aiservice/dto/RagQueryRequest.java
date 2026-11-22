package com.fitness.aiservice.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RagQueryRequest {

    @NotBlank(message = "Query text is required")
    @Size(max = 1000, message = "Query must be at most 1000 characters")
    private String query;

    /** "WORKOUT", "DIET", "ALL", or null for no category constraint. */
    private String category;

    @Min(value = 1, message = "maxResults must be at least 1")
    @Max(value = 25, message = "maxResults must be at most 25")
    private Integer maxResults;

    /**
     * Minimum LangChain4j relevance in [0,1]. Note 0.5 means cosine 0, so anything
     * at or below 0.5 filters nothing. Leave null to use the configured default.
     */
    @Min(value = 0, message = "minScore must be between 0 and 1")
    @Max(value = 1, message = "minScore must be between 0 and 1")
    private Double minScore;
}
