package com.fitness.common.web;

import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Supplies {@link UserContext} values for parameters annotated with {@link CurrentUser}.
 *
 * <p>This is the same extension point Spring MVC uses for {@code @PathVariable},
 * {@code @RequestBody} and friends: for every controller parameter the
 * {@code RequestMappingHandlerAdapter} asks each registered
 * {@link HandlerMethodArgumentResolver} whether it {@link #supportsParameter supports} it,
 * and the first that says yes {@link #resolveArgument resolves} the value.
 */
public class CurrentUserArgumentResolver implements HandlerMethodArgumentResolver {

    private static final String ROLE_PREFIX = "ROLE_";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentUser.class)
                && UserContext.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public UserContext resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                       NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        return fromSecurityContext();
    }

    /** Also used outside MVC, e.g. by a service that needs the caller deep in a call stack. */
    public static UserContext fromSecurityContext() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            return fromJwt(token.getToken(), roles(token));
        }
        // Reaching a @CurrentUser parameter unauthenticated means the security config let
        // an endpoint through that should not have been; fail closed with a 401.
        throw new AuthenticationCredentialsNotFoundException("No authenticated user for this request");
    }

    static UserContext fromJwt(Jwt jwt, Set<String> roles) {
        return new UserContext(
                jwt.getSubject(),
                jwt.getClaimAsString("email"),
                jwt.getClaimAsString("firstName"),
                jwt.getClaimAsString("lastName"),
                roles);
    }

    private static Set<String> roles(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .collect(Collectors.toUnmodifiableSet());
    }
}
