package com.fitness.common.security;

import com.fitness.common.error.ErrorCode;
import com.fitness.common.error.ProblemResponseWriter;
import com.fitness.common.error.Problems;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;

/**
 * Makes Spring Security's 401 and 403 responses use the same problem body as every other
 * error.
 *
 * <p>These run inside the security filter chain, before the DispatcherServlet, so
 * {@code @RestControllerAdvice} never sees them. Each one first delegates to Spring's bearer
 * token implementation, which sets the RFC 6750 {@code WWW-Authenticate} header (it tells
 * the client <em>why</em> the token was rejected, e.g. {@code error="invalid_token"}), and
 * then writes the body.
 */
public final class ProblemSecurityHandlers {

    private ProblemSecurityHandlers() {
    }

    public static AuthenticationEntryPoint authenticationEntryPoint(ProblemResponseWriter writer) {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (HttpServletRequest request, HttpServletResponse response, AuthenticationException ex) -> {
            bearer.commence(request, response, ex);
            write(writer, response, ErrorCode.UNAUTHENTICATED,
                    "A valid bearer token is required.", request.getRequestURI());
        };
    }

    public static AccessDeniedHandler accessDeniedHandler(ProblemResponseWriter writer) {
        BearerTokenAccessDeniedHandler bearer = new BearerTokenAccessDeniedHandler();
        return (HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex) -> {
            bearer.handle(request, response, ex);
            write(writer, response, ErrorCode.ACCESS_DENIED,
                    "You do not have permission to perform this action.", request.getRequestURI());
        };
    }

    private static void write(ProblemResponseWriter writer, HttpServletResponse response,
                              ErrorCode code, String detail, String path) throws IOException {
        if (!response.isCommitted()) {
            writer.write(response, Problems.of(code, detail, path));
        }
    }
}
