package com.fitness.common.http;

import com.fitness.common.error.UpstreamServiceException;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;

import java.net.URI;
import java.util.Map;

/**
 * Turns a logical service id ({@code USER-SERVICE}) into the base URI of one live instance.
 *
 * <p>This is the work {@code @LoadBalanced} hides behind a {@code lb://} URL: ask the
 * discovery-backed {@link LoadBalancerClient} for an instance (round-robin by default) and
 * use its host and port. Doing it explicitly lets {@link ServiceHttpClient} use the JDK
 * {@code HttpClient}, which knows nothing about service discovery.
 */
@FunctionalInterface
public interface ServiceEndpointResolver {

    URI resolve(String serviceId);

    /**
     * Discovery-backed resolver. {@code overrides} maps a service id to a fixed URL and wins
     * over discovery - used for local runs without Eureka and by tests pointing at a stub.
     */
    static ServiceEndpointResolver discovery(LoadBalancerClient loadBalancer, Map<String, URI> overrides) {
        return serviceId -> {
            URI override = overrides.get(serviceId);
            if (override != null) {
                return override;
            }
            ServiceInstance instance = loadBalancer.choose(serviceId);
            if (instance == null) {
                throw UpstreamServiceException.unavailable(serviceId, null);
            }
            return instance.getUri();
        };
    }

    static ServiceEndpointResolver fixed(URI baseUri) {
        return serviceId -> baseUri;
    }
}
