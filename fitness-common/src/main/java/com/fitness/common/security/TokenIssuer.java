package com.fitness.common.security;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Signs JWTs. Used by the user service to issue login tokens and by every service to sign
 * its own short-lived service-to-service tokens.
 *
 * <p>It uses Spring Security's {@link JwtEncoder} (Nimbus JOSE underneath) - the same library
 * that validates tokens on the other side - so the platform has one JWT implementation, not two.
 *
 * <p>A token is three Base64URL parts, {@code header.payload.signature}. The payload is
 * readable by anyone; the HMAC-SHA256 signature is what makes it trustworthy: only a holder of
 * the secret can produce it, and changing a single claim invalidates it.
 */
public class TokenIssuer {

    public static final String ROLES_CLAIM = "roles";

    private final JwtEncoder encoder;
    private final String issuer;
    private final Clock clock;

    public TokenIssuer(JwtEncoder encoder, String issuer, Clock clock) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.clock = clock;
    }

    public IssuedToken issue(String subject, Collection<String> roles, Map<String, Object> extraClaims, Duration ttl) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(subject)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(ROLES_CLAIM, List.copyOf(roles));
        extraClaims.forEach((name, value) -> {
            if (value != null) {
                claims.claim(name, value);
            }
        });
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new IssuedToken(token, expiresAt);
    }

    public record IssuedToken(String value, Instant expiresAt) {
    }
}
