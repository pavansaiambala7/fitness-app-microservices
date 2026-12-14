package com.fitness.common.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.error.UpstreamServiceException;
import com.fitness.common.http.CircuitBreaker;
import com.fitness.common.http.ServiceEndpointResolver;
import com.fitness.common.http.ServiceHttpClient;
import com.fitness.common.security.SelfSignedServiceTokenProvider;
import com.fitness.common.security.ServiceTokenProvider;
import com.fitness.common.security.TokenIssuer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;

/**
 * Beans for calling other services: one shared JDK {@link HttpClient}, the service-token
 * provider, the service-id resolver and a factory for complete clients.
 *
 * <p>Ordered after the security auto-configuration because the token provider needs its
 * {@link TokenIssuer}.
 */
@AutoConfiguration(after = ResourceServerSecurityAutoConfiguration.class)
@EnableConfigurationProperties({ServiceClientProperties.class, FitnessSecurityProperties.class})
public class ServiceClientAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public HttpClient serviceHttpClient(ServiceClientProperties properties) {
        return ServiceHttpClient.newHttpClient(properties.connectTimeout());
    }

    /**
     * The service's own identity for outbound calls. The name comes from the
     * {@link Environment} handed to this method - the programmatic equivalent of
     * {@code @Value("${spring.application.name}")}, without a field to inject into.
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(TokenIssuer.class)
    public ServiceTokenProvider serviceTokenProvider(TokenIssuer tokenIssuer, FitnessSecurityProperties security,
                                                     Environment environment) {
        String name = environment.getProperty("spring.application.name", "unknown-service");
        return new SelfSignedServiceTokenProvider(tokenIssuer, name, security.jwt().serviceTokenTtl(), Clock.systemUTC());
    }

    /**
     * {@link ObjectProvider} rather than a direct {@code LoadBalancerClient} parameter: the
     * load balancer is optional (absent in tests and when discovery is off), and the provider
     * defers the lookup to the first call instead of failing at startup.
     */
    @Bean
    @ConditionalOnMissingBean
    public ServiceEndpointResolver serviceEndpointResolver(ServiceClientProperties properties,
                                                           ObjectProvider<LoadBalancerClient> loadBalancer) {
        return serviceId -> {
            URI override = properties.urls().get(serviceId);
            if (override != null) {
                return override;
            }
            LoadBalancerClient client = loadBalancer.getIfAvailable();
            if (client == null) {
                throw UpstreamServiceException.unavailable(serviceId, null);
            }
            return ServiceEndpointResolver.discovery(client, properties.urls()).resolve(serviceId);
        };
    }

    /** Builds a fully configured client - timeouts, service token, circuit breaker - for one upstream. */
    @Bean
    @ConditionalOnMissingBean
    public ServiceClientFactory serviceClientFactory(ServiceEndpointResolver resolver, HttpClient httpClient,
                                                     ObjectMapper objectMapper,
                                                     ObjectProvider<ServiceTokenProvider> tokens,
                                                     ServiceClientProperties properties) {
        return serviceId -> new ServiceHttpClient(serviceId, resolver, httpClient, objectMapper,
                tokens.getIfAvailable(), properties.requestTimeout(),
                new CircuitBreaker(serviceId, properties.breakerFailureThreshold(),
                        properties.breakerOpenDuration(), Clock.systemUTC()));
    }

    /** One {@link ServiceHttpClient} per upstream service id. */
    @FunctionalInterface
    public interface ServiceClientFactory {
        ServiceHttpClient create(String serviceId);
    }
}
