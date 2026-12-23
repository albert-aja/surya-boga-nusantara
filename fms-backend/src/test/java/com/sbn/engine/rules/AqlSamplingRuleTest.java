package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AqlSamplingRuleTest {

    private final AqlSamplingRule rule = new AqlSamplingRule();
    private final Map<String, Object> params = Map.of("acceptMaxDefectPct", 2.0, "conditionalMaxDefectPct", 4.0);

    private List<String> flagCodes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsAqlSampling() {
        assertThat(rule.code()).isEqualTo("AQL_SAMPLING");
    }

    @Test
    void acceptsAtOrBelowAcceptLimit() {
        RuleResult r = rule.evaluate(new AqlInput(50, 1), params);
        assertThat(r.metrics().get("defectPct")).isEqualByComparingTo("2.00");
        assertThat(flagCodes(r)).containsExactly("LOT_ACCEPTED");
    }

    @Test
    void conditionalBetweenLimits() {
        RuleResult r = rule.evaluate(new AqlInput(50, 2), params);
        assertThat(r.metrics().get("defectPct")).isEqualByComparingTo("4.00");
        assertThat(flagCodes(r)).containsExactly("CONDITIONAL_USE_REWORK");
    }

    @Test
    void rejectsAboveConditionalLimit() {
        RuleResult r = rule.evaluate(new AqlInput(50, 3), params);
        assertThat(r.metrics().get("defectPct")).isEqualByComparingTo("6.00");
        assertThat(flagCodes(r)).containsExactly("LOT_REJECTED_RETURN");
    }

    @Test
    void zeroSampleSizeIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new AqlInput(0, 0), params))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("sampleSize must be > 0");
    }

    @Test
    void defectiveAboveSampleIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new AqlInput(50, 51), params))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void negativeDefectiveIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new AqlInput(50, -1), params))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingParamIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new AqlInput(50, 1), Map.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("acceptMaxDefectPct");
    }

    @Test
    void stepsShowTheFormula() {
        assertThat(rule.evaluate(new AqlInput(50, 1), params).steps())
                .anyMatch(s -> s.contains("defect% = defective / sample * 100"));
    }

    @Test
    void invertedLimitsAreRejected() {
        assertThatThrownBy(() -> rule.evaluate(new AqlInput(50, 1),
                Map.of("acceptMaxDefectPct", 4.0, "conditionalMaxDefectPct", 2.0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("acceptMaxDefectPct");
    }
}
