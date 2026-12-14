package com.fitness.activityservice.web;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.filter.ShallowEtagHeaderFilter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** MVC customisations specific to this service. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addFormatters(FormatterRegistry registry) {
        registry.addConverterFactory(new CaseInsensitiveEnumConverterFactory());
    }

    /**
     * Conditional GETs for the stats endpoint the dashboard polls.
     *
     * <p>{@link ShallowEtagHeaderFilter} buffers the response, hashes the body into an ETag,
     * and compares it with the request's {@code If-None-Match}. On a match it discards the body
     * and answers {@code 304 Not Modified}. "Shallow" because the server still computes the
     * statistics - what it saves is bandwidth and client-side work, not database load.
     * Scoped to one URL: buffering a CSV export in memory to hash it would defeat streaming.
     */
    @Bean
    public FilterRegistrationBean<ShallowEtagHeaderFilter> statsEtagFilter() {
        FilterRegistrationBean<ShallowEtagHeaderFilter> registration =
                new FilterRegistrationBean<>(new ShallowEtagHeaderFilter());
        registration.addUrlPatterns("/api/activities/stats");
        registration.setName("statsEtagFilter");
        return registration;
    }
}
