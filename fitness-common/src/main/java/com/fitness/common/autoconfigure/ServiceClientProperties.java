package com.fitness.common.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

/**
 * Outbound service-to-service calls, bound from {@code fitness.service-client.*}.
 *
 * @param connectTimeout          TCP connect timeout for the shared {@code HttpClient}
 * @param requestTimeout          per-request timeout (time to first response byte)
 * @param breakerFailureThreshold consecutive failures that open a circuit
 * @param breakerOpenDuration     how long an open circuit fails fast before one trial call
 * @param urls                    fixed base URLs by service id, overriding discovery (local runs, tests)
 */
@ConfigurationProperties("fitness.service-client")
public record ServiceClientProperties(
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration requestTimeout,
        @DefaultValue("5") int breakerFailureThreshold,
        @DefaultValue("30s") Duration breakerOpenDuration,
        Map<String, URI> urls) {

    public ServiceClientProperties {
        urls = urls == null ? Map.of() : Map.copyOf(urls);
    }
}
