package com.fitness.activityservice.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Stores the free-form telemetry map as a JSON string.
 *
 * <p>A JPA {@link AttributeConverter} translates between an entity attribute type and a
 * column type on every read and write. It keeps the entity portable - a native JSON column
 * would need dialect-specific mapping on MySQL and PostgreSQL.
 *
 * <p>The {@link ObjectMapper} is a static constant: it is thread-safe once configured and
 * expensive to create, so one instance is shared by every converter call.
 */
@Converter
public class MetricsConverter implements AttributeConverter<Map<String, Object>, String> {

    private static final Logger log = LoggerFactory.getLogger(MetricsConverter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    // An anonymous subclass captures the full generic type, which plain Map.class would erase.
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    @Override
    public String convertToDatabaseColumn(Map<String, Object> attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(attribute);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("additionalMetrics is not serialisable as JSON", e);
        }
    }

    @Override
    public Map<String, Object> convertToEntityAttribute(String column) {
        if (column == null || column.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(column, MAP_TYPE);
        } catch (JsonProcessingException e) {
            // One malformed row must not break the whole listing.
            log.warn("Unreadable additionalMetrics, returning empty map: {}", e.getOriginalMessage());
            return Map.of();
        }
    }
}
