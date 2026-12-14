package com.fitness.common.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * Token settings shared by every service, bound from {@code fitness.security.*}.
 *
 * <p>The user service <em>issues</em> tokens at login; every service (gateway included)
 * <em>validates</em> them with the same secret. Because each service checks the signature
 * itself, a request that bypasses the gateway and hits a service port directly is still
 * rejected without a valid token.
 *
 * @param jwt         signing secret, issuer and lifetimes
 * @param publicPaths Ant-style paths reachable without a token, e.g. {@code /api/auth/**}
 */
@ConfigurationProperties("fitness.security")
public record FitnessSecurityProperties(@DefaultValue Jwt jwt, @DefaultValue List<String> publicPaths) {

    public FitnessSecurityProperties {
        publicPaths = publicPaths == null ? List.of() : List.copyOf(publicPaths);
    }

    /**
     * @param secret          Base64-encoded HMAC key, at least 256 bits. Supplied through the
     *                        {@code JWT_SECRET} environment variable, never committed.
     * @param issuer          written into {@code iss} and checked on every token
     * @param userTokenTtl    lifetime of a login token
     * @param serviceTokenTtl lifetime of a service-to-service token
     */
    public record Jwt(
            String secret,
            @DefaultValue("fitness-platform") String issuer,
            @DefaultValue("24h") Duration userTokenTtl,
            @DefaultValue("5m") Duration serviceTokenTtl) {

        /** HS256 needs a key at least as long as its output: 256 bits. */
        static final int MIN_KEY_BYTES = 32;

        /**
         * Decodes and checks the secret. Called when the key is first needed rather than in the
         * compact constructor, so the error names the property instead of surfacing as a bean
         * binding failure.
         */
        public byte[] keyBytes() {
            if (secret == null || secret.isBlank()) {
                throw new IllegalStateException(
                        "fitness.security.jwt.secret is not set. Provide a Base64 key of at least 32 bytes "
                                + "through the JWT_SECRET environment variable (e.g. `openssl rand -base64 48`).");
            }
            byte[] key;
            try {
                key = Base64.getDecoder().decode(secret.trim());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("fitness.security.jwt.secret is not valid Base64", e);
            }
            if (key.length < MIN_KEY_BYTES) {
                throw new IllegalStateException("fitness.security.jwt.secret decodes to " + key.length
                        + " bytes; HS256 needs at least " + MIN_KEY_BYTES);
            }
            return key;
        }
    }
}
