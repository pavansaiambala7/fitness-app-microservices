package com.fitness.common.error;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Writes a {@link ProblemDetail} straight onto a servlet response.
 *
 * <p>Used by code that runs <em>outside</em> Spring MVC - servlet filters, Spring
 * Security's entry point and access-denied handler - where there is no message-converter
 * machinery to do it. Going through the Boot-configured {@link ObjectMapper} matters: it
 * carries Spring's ProblemDetail mixin, which flattens the extension properties to the
 * top level of the JSON instead of nesting them under {@code "properties"}.
 */
public class ProblemResponseWriter {

    private final ObjectMapper objectMapper;

    public ProblemResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletResponse response, ProblemDetail problem) throws IOException {
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(), problem);
        response.flushBuffer();
    }
}
