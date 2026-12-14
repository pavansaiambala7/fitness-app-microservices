package com.fitness.common.web;

import com.fitness.common.error.PreconditionFailedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ETagsTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"*", "\"3\"", "W/\"3\"", "\"1\", \"3\""})
    @DisplayName("Absent, wildcard or matching If-Match passes")
    void matching(String ifMatch) {
        assertThatCode(() -> ETags.checkIfMatch(ifMatch, 3L, "User")).doesNotThrowAnyException();
    }

    @org.junit.jupiter.api.Test
    @DisplayName("A null version (never flushed) does not throw NullPointerException")
    void nullVersion() {
        assertThatCode(() -> ETags.checkIfMatch(null, null, "User")).doesNotThrowAnyException();
        assertThatCode(() -> ETags.checkIfMatch("\"0\"", null, "User")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"2\"", "\"4\"", "3", "\"1\", \"2\""})
    @DisplayName("A stale or malformed If-Match is a 412")
    void stale(String ifMatch) {
        assertThatThrownBy(() -> ETags.checkIfMatch(ifMatch, 3L, "User"))
                .isInstanceOf(PreconditionFailedException.class);
    }
}
