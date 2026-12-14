package com.fitness.aiservice.recommendation.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * One line of advice. A record as a JPA {@code @Embeddable} (supported since Hibernate 6.2):
 * an immutable value with no identity, which is exactly what an embeddable is. Hibernate builds
 * it through the canonical constructor.
 */
@Embeddable
public record AdviceItem(
        @Enumerated(EnumType.STRING) @Column(name = "category", nullable = false, length = 32) AdviceCategory category,
        @Column(name = "text", nullable = false, length = 1000) String text) {
}
