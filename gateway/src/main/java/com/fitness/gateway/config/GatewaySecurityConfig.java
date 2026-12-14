package com.fitness.gateway.config;

import com.fitness.common.autoconfigure.FitnessSecurityProperties;
import com.fitness.common.error.ProblemResponseWriter;
import com.fitness.common.security.ProblemSecurityHandlers;
import com.fitness.common.security.RolesClaimJwtAuthenticationConverter;
import com.fitness.gateway.ratelimit.RateLimitFilter;
import com.fitness.gateway.ratelimit.RateLimiter;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Duration;
import java.util.List;

/**
 * The edge's security: the same JWT validation as every service, plus CORS and rate limiting,
 * which only the edge needs. Declaring a {@link SecurityFilterChain} here makes the shared
 * default chain from fitness-common back off ({@code @ConditionalOnMissingBean}); the decoder,
 * the roles converter and the problem handlers are still the shared ones.
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(GatewayProperties.class)
public class GatewaySecurityConfig {

    @Bean
    public SecurityFilterChain gatewayFilterChain(HttpSecurity http, FitnessSecurityProperties security,
                                                  RolesClaimJwtAuthenticationConverter jwtConverter,
                                                  ProblemResponseWriter writer) throws Exception {
        String[] publicPaths = security.publicPaths().toArray(String[]::new);
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> { }) // uses the CorsConfigurationSource bean below
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                            // Preflight carries no credentials and must never be challenged,
                            // or the browser reports a CORS failure instead of a 401.
                            .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                            .requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll();
                    if (publicPaths.length > 0) {
                        auth.requestMatchers(publicPaths).permitAll(); // /api/auth/**
                    }
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter))
                        .authenticationEntryPoint(ProblemSecurityHandlers.authenticationEntryPoint(writer))
                        .accessDeniedHandler(ProblemSecurityHandlers.accessDeniedHandler(writer)))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(ProblemSecurityHandlers.authenticationEntryPoint(writer)))
                .build();
    }

    /**
     * The single source of CORS policy. A second one (the old gateway also had a
     * {@code globalcors} block) puts two {@code Access-Control-Allow-Origin} headers on a
     * response, which browsers reject outright.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(GatewayProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(properties.cors().allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "If-Match", "If-None-Match",
                "X-Request-ID"));
        // Readable by browser code, so the client can back off and use ETags.
        config.setExposedHeaders(List.of("X-RateLimit-Limit", "X-RateLimit-Remaining", "Retry-After", "ETag",
                "Location", "X-Request-ID"));
        // Bearer tokens travel in a header, not cookies: no credentials mode needed.
        config.setAllowCredentials(false);
        config.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public RateLimiter rateLimiter(GatewayProperties properties) {
        return new RateLimiter(properties.rateLimit(), System::nanoTime);
    }

    /**
     * Order 0 runs after Spring Security's chain (order -100), so the user is known. A filter
     * registration rather than a filter bean makes the position explicit.
     */
    @Bean
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilter(RateLimiter limiter, ProblemResponseWriter writer) {
        FilterRegistrationBean<RateLimitFilter> registration = new FilterRegistrationBean<>(
                new RateLimitFilter(limiter, writer));
        registration.setOrder(0);
        registration.addUrlPatterns("/api/*");
        registration.setName("rateLimitFilter");
        return registration;
    }
}
