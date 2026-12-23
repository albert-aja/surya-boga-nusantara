package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PearsonStandardizationRuleTest {

    private final PearsonStandardizationRule rule = new PearsonStandardizationRule();

    private static PearsonInput in(String low, String high, String target, String batch) {
        return new PearsonInput(new BigDecimal(low), new BigDecimal(high), new BigDecimal(target), new BigDecimal(batch));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsPearsonStandardization() {
        assertThat(rule.code()).isEqualTo("PEARSON_STANDARDIZATION");
    }

    @Test
    void blendsTheTwoStreamsToTheTarget() {
        RuleResult r = rule.evaluate(in("3.0", "33.0", "12.0", "100"), Map.of());
        assertThat(r.metrics().get("highKg")).isEqualByComparingTo("30.000");
        assertThat(r.metrics().get("lowKg")).isEqualByComparingTo("70.000");
        assertThat(codes(r)).containsExactly("DOSING_ADJUSTED");
        assertThat(r.flags().get(0).severity()).isEqualTo(Severity.INFO);
    }

    @Test
    void targetAtEitherEndNeedsOnlyThatStream() {
        assertThat(rule.evaluate(in("3", "33", "3", "100"), Map.of()).metrics().get("highKg")).isEqualByComparingTo("0.000");
        assertThat(rule.evaluate(in("3", "33", "33", "100"), Map.of()).metrics().get("lowKg")).isEqualByComparingTo("0.000");
    }

    @Test
    void aTargetOutsideTheStreamsCannotBeReached() {
        for (String target : List.of("40", "2")) {
            RuleResult r = rule.evaluate(in("3", "33", target, "100"), Map.of());
            assertThat(codes(r)).containsExactly("OUT_OF_CORRECTION_RANGE");
            assertThat(r.metrics()).doesNotContainKey("highKg").doesNotContainKey("lowKg");
            assertThat(r.flags().get(0).severity()).isEqualTo(Severity.BLOCK);
        }
    }

    @Test
    void massesAddUpToTheBatch() {
        RuleResult r = rule.evaluate(in("0.5", "3.7", "2.0", "1000"), Map.of());
        assertThat(r.metrics().get("highKg").add(r.metrics().get("lowKg"))).isEqualByComparingTo("1000.000");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("33", "33", "33", "100"), Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("40", "33", "35", "100"), Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("3", "33", "12", "0"), Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new PearsonInput(null, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE), Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("-1", "33", "12", "100"), Map.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
