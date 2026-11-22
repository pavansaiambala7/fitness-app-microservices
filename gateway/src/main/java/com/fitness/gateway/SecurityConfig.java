package com.fitness.gateway;

import com.fitness.gateway.ratelimit.RateLimitProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebFluxSecurity
@EnableConfigurationProperties(RateLimitProperties.class)
public class SecurityConfig {

    /**
     * Allowed browser origins. Comes from configuration so the deployed origin can
     * differ from the dev server without a rebuild.
     */
    private final List<String> allowedOrigins;

    public SecurityConfig(
            @org.springframework.beans.factory.annotation.Value("${gateway.cors.allowed-origins:http://localhost:5173}")
            String allowedOriginsCsv) {
        this.allowedOrigins = Arrays.stream(allowedOriginsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                // The gateway is a stateless resource server: there is no session and no
                // browser form to protect, and every mutating call carries a bearer token
                // that an attacker's site cannot read or replay.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(Customizer.withDefaults())
                .authorizeExchange(exchange -> exchange
                        // Preflight carries no credentials and must never be challenged,
                        // otherwise the browser reports a CORS failure instead of a 401.
                        .pathMatchers(HttpMethod.OPTIONS).permitAll()
                        .pathMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }

    /**
     * The single source of CORS policy for the gateway.
     *
     * <p>The `spring.cloud.gateway.globalcors` block that used to sit alongside this
     * has been removed. Two active CORS configurations put two
     * Access-Control-Allow-Origin headers on one response, which browsers reject
     * outright - and that block also paired a wildcard origin with credentials,
     * which the CORS spec forbids.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "Accept"));
        // Exposed so the browser client can read its remaining budget and back off.
        config.setExposedHeaders(Arrays.asList(
                "X-RateLimit-Limit", "X-RateLimit-Remaining", "X-RateLimit-Reset", "Retry-After"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
