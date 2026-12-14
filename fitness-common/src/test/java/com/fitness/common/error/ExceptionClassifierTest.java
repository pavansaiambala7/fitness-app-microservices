package com.fitness.common.error;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionClassifierTest {

    @Test
    @DisplayName("A domain exception keeps its own code")
    void domainException() {
        assertThat(ExceptionClassifier.classify(new ResourceNotFoundException("Activity", 7)))
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    @DisplayName("A refused connection buried in wrappers is still a 503")
    void wrappedConnectException() {
        Exception wrapped = new IllegalStateException("proxy failed",
                new IOException("I/O error", new ConnectException("Connection refused")));

        assertThat(ExceptionClassifier.classify(wrapped)).isEqualTo(ErrorCode.UPSTREAM_UNAVAILABLE);
    }

    @Test
    @DisplayName("A request timeout is a 504")
    void timeout() {
        assertThat(ExceptionClassifier.classify(new RuntimeException(new HttpTimeoutException("timed out"))))
                .isEqualTo(ErrorCode.UPSTREAM_TIMEOUT);
    }

    @Test
    @DisplayName("An HTTP client 503 or 504 keeps its meaning; other statuses do not")
    void httpClientStatuses() {
        assertThat(ExceptionClassifier.classify(org.springframework.web.client.HttpServerErrorException.create(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "no instance", null, null, null)))
                .isEqualTo(ErrorCode.UPSTREAM_UNAVAILABLE);
        assertThat(ExceptionClassifier.classify(org.springframework.web.client.HttpServerErrorException.create(
                org.springframework.http.HttpStatus.GATEWAY_TIMEOUT, "slow", null, null, null)))
                .isEqualTo(ErrorCode.UPSTREAM_TIMEOUT);
        assertThat(ExceptionClassifier.classify(org.springframework.web.client.HttpServerErrorException.create(
                org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR, "boom", null, null, null)))
                .isEqualTo(ErrorCode.INTERNAL_ERROR);
    }

    @Test
    @DisplayName("Anything else is a 500")
    void unknown() {
        assertThat(ExceptionClassifier.classify(new NullPointerException())).isEqualTo(ErrorCode.INTERNAL_ERROR);
    }

    @Test
    @DisplayName("A cause chain that loops back on itself terminates")
    void cyclicCauseChain() {
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);

        assertThat(ExceptionClassifier.classify(a)).isEqualTo(ErrorCode.INTERNAL_ERROR);
    }
}
