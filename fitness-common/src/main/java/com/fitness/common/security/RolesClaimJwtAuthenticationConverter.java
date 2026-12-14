package com.fitness.common.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Collection;
import java.util.List;

/**
 * Turns a validated JWT into a Spring Security {@code Authentication}.
 *
 * <p>Spring's default converter only reads the {@code scope} claim. Our tokens carry roles in
 * a {@code roles} array ({@code ["USER"]}, {@code ["USER","ADMIN"]}, {@code ["SERVICE"]}); each
 * becomes a {@code ROLE_}-prefixed authority, the convention {@code hasRole('ADMIN')} expects.
 */
public class RolesClaimJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = roles(jwt).stream()
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        // The principal name is the subject: the user id every service keys its data by.
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }

    static Collection<String> roles(Jwt jwt) {
        // The claim is untyped JSON: check the shape before trusting it.
        if (jwt.getClaims().get(TokenIssuer.ROLES_CLAIM) instanceof Collection<?> roles) {
            return roles.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
