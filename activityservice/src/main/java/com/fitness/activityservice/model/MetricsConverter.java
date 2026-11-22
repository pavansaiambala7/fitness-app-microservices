package com.fitness.activityservice.model;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.Map;

/**
 * Persists the free-form telemetry map as a JSON string. A converter is used
 * instead of a native JSON column type so the same entity works on MySQL,
 * PostgreSQL and H2 without dialect-specific mapping.
 */
@Converter
@Slf4j
public class MetricsConverter implements AttributeConverter<Map<String, Object>, String> {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> TYPE = new TypeReference<>() {
    };

    @Override
    public String convertToDatabaseColumn(Map<String, Object> attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(attribute);
        } catch (Exception e) {
            log.warn("Could not serialise additionalMetrics, storing null: {}", e.getMessage());
            return null;
        }
    }

    @Override
    public Map<String, Object> convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return MAPPER.readValue(dbData, TYPE);
        } catch (Exception e) {
            // A malformed row must not take down the whole listing.
            log.warn("Could not deserialise additionalMetrics, returning empty map: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }
}
