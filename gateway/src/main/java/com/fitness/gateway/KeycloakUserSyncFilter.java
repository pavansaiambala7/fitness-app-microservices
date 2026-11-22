package com.fitness.gateway;

import com.fitness.gateway.user.RegisterRequest;
import com.fitness.gateway.user.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Propagates the caller's identity downstream and provisions them in the user
 * service on first sight.
 *
 * <p>Two things changed here relative to the original filter, both security
 * relevant:
 *
 * <ul>
 *   <li>The identity comes from the <b>validated</b> {@link Jwt} that Spring
 *       Security has already verified against the Keycloak JWK set, not from
 *       re-parsing the raw Authorization header with {@code SignedJWT.parse()},
 *       which decodes without checking the signature.</li>
 *   <li>Any inbound {@code X-User-ID} header is <b>overwritten</b>, never
 *       honoured. Previously an inbound header took precedence over the token, so
 *       any caller could set {@code X-User-ID} to another user's subject and read
 *       or write their data.</li>
 * </ul>
 *
 * <p>Ordered after Spring Security (-100) so the security context is populated,
 * and after the rate limiter so a flood is rejected before it can cause a
 * provisioning call.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
@Slf4j
@RequiredArgsConstructor
public class KeycloakUserSyncFilter implements WebFilter {

    public static final String USER_ID_HEADER = "X-User-ID";

    private final UserService userService;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(JwtAuthenticationToken::getToken)
                .flatMap(jwt -> syncAndForward(exchange, chain, jwt))
                // No JWT (a permitted anonymous path such as actuator health): strip any
                // inbound X-User-ID so an unauthenticated caller cannot inject one.
                .switchIfEmpty(Mono.defer(() -> chain.filter(withoutUserHeader(exchange))));
    }

    private Mono<Void> syncAndForward(ServerWebExchange exchange, WebFilterChain chain, Jwt jwt) {
        String keycloakId = jwt.getSubject();
        if (keycloakId == null || keycloakId.isBlank()) {
            log.warn("Validated JWT has no subject claim; forwarding without a user id");
            return chain.filter(withoutUserHeader(exchange));
        }

        return userService.validateUser(keycloakId)
                .flatMap(exists -> exists
                        ? Mono.empty()
                        : userService.registerUser(toRegisterRequest(jwt)).then(Mono.empty()))
                // Provisioning is best-effort. If the user service is unavailable the
                // request still goes through with the verified identity attached; the
                // downstream service decides whether it can serve an unknown user.
                .onErrorResume(e -> {
                    log.warn("User sync failed for subject {}: {}", keycloakId, e.getMessage());
                    return Mono.empty();
                })
                .then(Mono.defer(() -> chain.filter(withUserHeader(exchange, keycloakId))));
    }

    private RegisterRequest toRegisterRequest(Jwt jwt) {
        RegisterRequest request = new RegisterRequest();
        request.setKeycloakId(jwt.getSubject());
        request.setEmail(jwt.getClaimAsString("email"));
        request.setFirstName(jwt.getClaimAsString("given_name"));
        request.setLastName(jwt.getClaimAsString("family_name"));
        // No password is sent. Keycloak owns this user's credentials, and the user
        // service stores null rather than a shared placeholder that would hash to the
        // same value for every synced account.
        return request;
    }

    private ServerWebExchange withUserHeader(ServerWebExchange exchange, String userId) {
        ServerHttpRequest mutated = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(USER_ID_HEADER);
                    headers.add(USER_ID_HEADER, userId);
                })
                .build();
        return exchange.mutate().request(mutated).build();
    }

    private ServerWebExchange withoutUserHeader(ServerWebExchange exchange) {
        ServerHttpRequest mutated = exchange.getRequest().mutate()
                .headers(headers -> headers.remove(USER_ID_HEADER))
                .build();
        return exchange.mutate().request(mutated).build();
    }
}
