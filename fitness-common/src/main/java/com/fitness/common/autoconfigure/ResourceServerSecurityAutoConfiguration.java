package com.fitness.common.autoconfigure;

import com.fitness.common.error.ProblemResponseWriter;
import com.fitness.common.security.ProblemSecurityHandlers;
import com.fitness.common.security.RolesClaimJwtAuthenticationConverter;
import com.fitness.common.security.TokenIssuer;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Clock;

/**
 * Makes every service validate the caller's JWT itself.
 *
 * <h2>Tokens</h2>
 * The user service issues HS256 tokens at login, signed with a secret every service shares
 * ({@code fitness.security.jwt.secret}). Each service verifies the signature, the expiry and the
 * issuer before a request reaches a controller, and reads the user id from the {@code sub}
 * claim. There is no identity provider to run and no trusted {@code X-User-ID} header: a
 * request sent straight to a service port, around the gateway, still needs a valid token.
 *
 * <p>A shared HMAC secret means any service could mint a user token. The stronger variant is
 * RS256: only the user service holds the private key and publishes the public one at a JWKS
 * URL. For a platform whose services are deployed together, the shared secret is the simpler
 * trade-off; the decoder bean is the single place to change it.
 *
 * <h2>The filter chain</h2>
 * Stateless - no session, no cookies, so no CSRF exposure: every request carries its own bearer
 * token, which a malicious site cannot attach. Finer rules are {@code @PreAuthorize} on methods.
 */
@AutoConfiguration(before = {SecurityAutoConfiguration.class, OAuth2ResourceServerAutoConfiguration.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(FitnessSecurityProperties.class)
@EnableMethodSecurity
public class ResourceServerSecurityAutoConfiguration {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private final FitnessSecurityProperties properties;

    public ResourceServerSecurityAutoConfiguration(FitnessSecurityProperties properties) {
        this.properties = properties;
    }

    private SecretKey signingKey() {
        return new SecretKeySpec(properties.jwt().keyBytes(), HMAC_SHA256);
    }

    /**
     * Verifies signature and algorithm (only HS256 is accepted - pinning it rules out
     * "alg: none" and algorithm-confusion attacks), expiry with a small clock skew, and issuer.
     */
    @Bean
    @ConditionalOnMissingBean
    public JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(signingKey())
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.jwt().issuer()));
        return decoder;
    }

    @Bean
    @ConditionalOnMissingBean
    public JwtEncoder jwtEncoder() {
        return new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(signingKey()));
    }

    @Bean
    @ConditionalOnMissingBean
    public TokenIssuer tokenIssuer(JwtEncoder jwtEncoder) {
        return new TokenIssuer(jwtEncoder, properties.jwt().issuer(), Clock.systemUTC());
    }

    @Bean
    @ConditionalOnMissingBean
    public RolesClaimJwtAuthenticationConverter rolesClaimJwtAuthenticationConverter() {
        return new RolesClaimJwtAuthenticationConverter();
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain resourceServerFilterChain(HttpSecurity http,
                                                         RolesClaimJwtAuthenticationConverter jwtConverter,
                                                         ProblemResponseWriter writer) throws Exception {
        String[] publicPaths = properties.publicPaths().toArray(String[]::new);
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    // ASYNC: the re-dispatch that completes a DeferredResult or a
                    // StreamingResponseBody. The request was authorized when it arrived;
                    // ERROR: the container's /error forward must render, not be challenged.
                    auth.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                            .requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll()
                            .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
                    if (publicPaths.length > 0) {
                        auth.requestMatchers(publicPaths).permitAll(); // e.g. /api/auth/** on the user service
                    }
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter))
                        .authenticationEntryPoint(ProblemSecurityHandlers.authenticationEntryPoint(writer))
                        .accessDeniedHandler(ProblemSecurityHandlers.accessDeniedHandler(writer)))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(ProblemSecurityHandlers.authenticationEntryPoint(writer))
                        .accessDeniedHandler(ProblemSecurityHandlers.accessDeniedHandler(writer)))
                .build();
    }
}
