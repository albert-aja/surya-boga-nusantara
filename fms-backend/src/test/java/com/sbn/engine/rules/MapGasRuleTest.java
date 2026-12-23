package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MapGasRuleTest {

    private final MapGasRule rule = new MapGasRule();
    private final Map<String, Object> params = Map.of("o2MaxPct", 2.0, "co2MinPct", 20, "co2MaxPct", 40);

    private static MapGasInput in(String o2, String co2, Boolean seal) {
        return new MapGasInput(new BigDecimal(o2), co2 == null ? null : new BigDecimal(co2), seal);
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsMapGas() {
        assertThat(rule.code()).isEqualTo("MAP_GAS");
    }

    @Test
    void goodPackHasNoFlagsAndReportsGas() {
        RuleResult r = rule.evaluate(in("1.5", "30", true), params);
        assertThat(codes(r)).isEmpty();
        assertThat(r.metrics().get("o2Pct")).isEqualByComparingTo("1.5");
        assertThat(r.metrics().get("co2Pct")).isEqualByComparingTo("30");
    }

    @Test
    void oxygenEdgeAndAbove() {
        assertThat(codes(rule.evaluate(in("2.0", "30", true), params))).isEmpty();
        RuleResult r = rule.evaluate(in("2.1", "30", true), params);
        assertThat(codes(r)).containsExactly("HIGH_RESIDUAL_OXYGEN");
        assertThat(r.flags().get(0).severity()).isEqualTo(Severity.BLOCK);
    }

    @Test
    void failedSealTestBlocks() {
        RuleResult r = rule.evaluate(in("1.0", "30", false), params);
        assertThat(codes(r)).containsExactly("SEAL_LEAK_SUSPECTED");
        assertThat(r.flags().get(0).severity()).isEqualTo(Severity.BLOCK);
    }

    @Test
    void co2OutsideBandWarnsWhenSealNotFailed() {
        RuleResult r = rule.evaluate(in("1.0", "45", null), params);
        assertThat(codes(r)).containsExactly("SEAL_LEAK_SUSPECTED");
        assertThat(r.flags().get(0).severity()).isEqualTo(Severity.WARN);
        assertThat(codes(rule.evaluate(in("1.0", "45", true), params))).containsExactly("SEAL_LEAK_SUSPECTED");
    }

    @Test
    void failedSealPlusBadCo2GivesOneBlockFlag() {
        RuleResult r = rule.evaluate(in("1.0", "45", false), params);
        assertThat(codes(r)).containsExactly("SEAL_LEAK_SUSPECTED");
        assertThat(r.flags().get(0).severity()).isEqualTo(Severity.BLOCK);
    }

    @Test
    void missingCo2SkipsTheBandCheck() {
        assertThat(codes(rule.evaluate(in("1.0", null, true), params))).isEmpty();
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new MapGasInput(null, null, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("-1", null, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("101", null, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1", "-1", null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1", "101", null), params)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("1", null, null), Map.of("co2MinPct", 20, "co2MaxPct", 40)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("o2MaxPct");
        assertThatThrownBy(() -> rule.evaluate(in("1", null, null), Map.of("o2MaxPct", 2, "co2MinPct", 20)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("co2");
        assertThatThrownBy(() -> rule.evaluate(in("1", null, null), Map.of("o2MaxPct", 2, "co2MaxPct", 40)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("co2");
        assertThatThrownBy(() -> rule.evaluate(in("1", null, null), Map.of("o2MaxPct", 2, "co2MinPct", 50, "co2MaxPct", 40)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1", null, null), Map.of("o2MaxPct", -1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("o2MaxPct");
    }
}
