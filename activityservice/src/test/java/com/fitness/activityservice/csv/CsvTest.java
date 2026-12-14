package com.fitness.activityservice.csv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvTest {

    @Test
    @DisplayName("Plain values are written as-is; nulls are empty")
    void plain() {
        assertThat(Csv.line("RUNNING", 30, null, 4.5)).isEqualTo("RUNNING,30,,4.5");
    }

    @Test
    @DisplayName("Commas, quotes and line breaks force quoting; quotes are doubled")
    void quoting() {
        assertThat(Csv.escape("a,b")).isEqualTo("\"a,b\"");
        assertThat(Csv.escape("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(Csv.escape("line\nbreak")).isEqualTo("\"line\nbreak\"");
    }

    @Test
    @DisplayName("Text that a spreadsheet would execute as a formula is neutralised; numbers are not")
    void formulaInjection() {
        assertThat(Csv.escape("=HYPERLINK(\"http://evil\")")).startsWith("\"'=");
        assertThat(Csv.escape("-5")).isEqualTo("-5");
    }

    @Test
    @DisplayName("Parsing honours quoted fields containing commas and escaped quotes")
    void parse() {
        assertThat(Csv.parse("RUNNING,\"Park, loop\",\"5 \"\"easy\"\" km\", 30 "))
                .containsExactly("RUNNING", "Park, loop", "5 \"easy\" km", "30");
    }

    @Test
    @DisplayName("Round trip: whatever escape() writes, parse() reads back")
    void roundTrip() {
        String line = Csv.line("a,b", "c\"d", "plain");
        assertThat(Csv.parse(line)).containsExactly("a,b", "c\"d", "plain");
    }

    @Test
    @DisplayName("An unterminated quote is rejected")
    void unterminated() {
        assertThatThrownBy(() -> Csv.parse("\"open,field")).isInstanceOf(IllegalArgumentException.class);
    }
}
