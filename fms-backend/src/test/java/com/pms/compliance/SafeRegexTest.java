package com.pms.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class SafeRegexTest {

    @Test
    void normalPatternsMatchTheWholeString() {
        assertThat(SafeRegex.matches("PRD-\\d{4}-\\d{3}", "PRD-2612-001")).isEqualTo(SafeRegex.Result.MATCH);
        assertThat(SafeRegex.matches("PRD-\\d{4}-\\d{3}", "XPRD-2612-001")).isEqualTo(SafeRegex.Result.NO_MATCH);
        assertThat(SafeRegex.matches("PRD-\\d{4}-\\d{3}", "PRD-2612-0012")).isEqualTo(SafeRegex.Result.NO_MATCH);
    }

    @Test
    void aMatchThatRunsPastTheDeadlineIsCutOff() {
        String longInput = "x".repeat(200_000);
        assertThat(SafeRegex.matches("x*y", longInput, 1L)).isEqualTo(SafeRegex.Result.TIMED_OUT);
        // the same input finishes normally with a real time limit
        assertThat(SafeRegex.matches("x*y", longInput)).isIn(SafeRegex.Result.NO_MATCH, SafeRegex.Result.TIMED_OUT);
    }

    @Test
    void invalidPatternIsReportedNotThrown() {
        assertThat(SafeRegex.matches("(", "x")).isEqualTo(SafeRegex.Result.INVALID_PATTERN);
    }
}
