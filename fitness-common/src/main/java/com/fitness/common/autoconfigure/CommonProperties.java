package com.fitness.common.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Tunables for the shared web layer, bound from {@code fitness.common.*}.
 *
 * <p>Durations bind from strings like {@code 750ms} or {@code 2s}; Boot converts them.
 */
@ConfigurationProperties("fitness.common")
public record CommonProperties(
        @DefaultValue("1s") Duration slowRequestThreshold,
        @DefaultValue("500ms") Duration slowMethodThreshold) {
}
