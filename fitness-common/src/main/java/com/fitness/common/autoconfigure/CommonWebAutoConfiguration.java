package com.fitness.common.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.error.ErrorHandlingFilter;
import com.fitness.common.error.GlobalExceptionHandler;
import com.fitness.common.error.ProblemErrorController;
import com.fitness.common.error.ProblemResponseWriter;
import com.fitness.common.logging.ExecutionTimeAspect;
import com.fitness.common.web.CorrelationIdFilter;
import com.fitness.common.web.CurrentUserArgumentResolver;
import com.fitness.common.web.RequestContextInterceptor;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.web.servlet.error.ErrorMvcAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * Wires the shared web layer into every servlet-based service.
 *
 * <h2>Auto-configuration</h2>
 * This class is listed in
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports},
 * so Spring Boot loads it from the jar exactly like its own starters - no component scan,
 * no {@code @Import} in the service. The {@code @Conditional...} annotations decide at
 * startup whether each bean applies; {@link ConditionalOnMissingBean} lets a service
 * replace any of them by declaring its own.
 *
 * <p>{@code before = ErrorMvcAutoConfiguration} matters: Boot's error configuration only
 * creates its {@code BasicErrorController} if no {@link ErrorController} exists yet, so ours
 * has to be registered first.
 *
 * <h2>Filter order</h2>
 * <pre>
 *   CorrelationIdFilter    HIGHEST_PRECEDENCE       request id into the MDC
 *   ErrorHandlingFilter    HIGHEST_PRECEDENCE + 10  catches anything thrown below
 *   Spring Security        -100                     authenticates the bearer token
 *   DispatcherServlet                               interceptors, then the controller
 * </pre>
 */
@AutoConfiguration(before = ErrorMvcAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(CommonProperties.class)
public class CommonWebAutoConfiguration implements WebMvcConfigurer {

    private final CommonProperties properties;

    public CommonWebAutoConfiguration(CommonProperties properties) {
        this.properties = properties;
    }

    @Bean
    @ConditionalOnMissingBean
    public ProblemResponseWriter problemResponseWriter(ObjectMapper objectMapper) {
        return new ProblemResponseWriter(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean(ErrorController.class)
    public ProblemErrorController problemErrorController() {
        return new ProblemErrorController();
    }

    /**
     * Registered explicitly rather than as a bare {@code Filter} bean, to spell out what a
     * registration controls: the order, the URL patterns, and which dispatches it sees.
     * ASYNC and ERROR are included so a DeferredResult completion and an /error forward
     * log under the same request id as the original request.
     */
    @Bean
    public FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
        FilterRegistrationBean<CorrelationIdFilter> registration = new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        registration.setName("correlationIdFilter");
        return registration;
    }

    @Bean
    public FilterRegistrationBean<ErrorHandlingFilter> errorHandlingFilter(ProblemResponseWriter writer) {
        FilterRegistrationBean<ErrorHandlingFilter> registration = new FilterRegistrationBean<>(new ErrorHandlingFilter(writer));
        registration.setOrder(ErrorHandlingFilter.ORDER);
        registration.addUrlPatterns("/*");
        registration.setName("errorHandlingFilter");
        return registration;
    }

    @Bean
    @ConditionalOnClass(name = "org.aspectj.lang.annotation.Aspect")
    public ExecutionTimeAspect executionTimeAspect() {
        return new ExecutionTimeAspect(properties.slowMethodThreshold());
    }

    // ------------------------------------------------------------ WebMvcConfigurer

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentUserArgumentResolver());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RequestContextInterceptor(properties.slowRequestThreshold()))
                .addPathPatterns("/api/**");
    }
}
