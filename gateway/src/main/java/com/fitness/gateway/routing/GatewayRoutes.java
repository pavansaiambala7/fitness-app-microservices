package com.fitness.gateway.routing;

import com.fitness.common.web.RequestContext;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RequestPredicate;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

import static org.springframework.cloud.gateway.server.mvc.filter.LoadBalancerFilterFunctions.lb;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.path;

/**
 * Routes, declared in Java with Spring MVC's functional endpoints.
 *
 * <p>Each route is a {@link RouterFunction}: a predicate (which requests), a handler ({@code http()}
 * proxies the request) and filters. {@code lb("USER-SERVICE")} asks the Eureka-backed load
 * balancer for an instance and points the proxy at it. Code instead of YAML means a typo in a
 * filter name fails compilation, not the first request.
 *
 * <p>The {@code Authorization} header is forwarded unchanged: every service validates the token
 * itself. Nothing here adds an identity header for services to trust.
 */
@Configuration
public class GatewayRoutes {

    @Bean
    public RouterFunction<ServerResponse> userServiceRoute() {
        return proxy("user-service", "USER-SERVICE",
                path("/api/auth/**").or(path("/api/users/**")).or(path("/api/admin/**")));
    }

    @Bean
    public RouterFunction<ServerResponse> activityServiceRoute() {
        return proxy("activity-service", "ACTIVITY-SERVICE", path("/api/activities/**"));
    }

    @Bean
    public RouterFunction<ServerResponse> aiServiceRoute() {
        return proxy("ai-service", "AI-SERVICE", path("/api/recommendations/**"));
    }

    private static RouterFunction<ServerResponse> proxy(String routeId, String serviceId, RequestPredicate predicate) {
        return route(routeId)
                .route(predicate, http())
                .before(GatewayRoutes::propagateRequestId)
                .filter(lb(serviceId))
                .build();
    }

    /**
     * Passes the correlation id assigned by the gateway's CorrelationIdFilter to the service, so
     * both log the request under one id.
     */
    static ServerRequest propagateRequestId(ServerRequest request) {
        String requestId = MDC.get(RequestContext.MDC_REQUEST_ID);
        if (requestId == null) {
            return request;
        }
        return ServerRequest.from(request)
                .headers(headers -> headers.set(RequestContext.REQUEST_ID_HEADER, requestId))
                .build();
    }
}
