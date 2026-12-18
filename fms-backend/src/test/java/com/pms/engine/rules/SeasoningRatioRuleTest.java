package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SeasoningRatioRuleTest {

    private final SeasoningRatioRule rule = new SeasoningRatioRule();
    private final Map<String, Object> params = Map.of("minGPerKg", 8, "maxGPerKg", 12, "clumpingGPerKg", 15);

    private static SeasoningInput in(String seasoningKg, String baseKg) {
        return new SeasoningInput(new BigDecimal(seasoningKg), new BigDecimal(baseKg));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsSeasoningRatio() {
        assertThat(rule.code()).isEqualTo("SEASONING_RATIO");
    }

    @Test
    void ratioInsideTheBandHasNoFlags() {
        RuleResult r = rule.evaluate(in("1", "100"), params);
        assertThat(r.metrics().get("gPerKg")).isEqualByComparingTo("10.00");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void edgesOfTheBandAreAccepted() {
        assertThat(codes(rule.evaluate(in("0.8", "100"), params))).isEmpty();
        assertThat(codes(rule.evaluate(in("1.2", "100"), params))).isEmpty();
    }

    @Test
    void justOutsideTheBandIsFlagged() {
        assertThat(codes(rule.evaluate(in("0.00799", "1"), params))).containsExactly("SEASONING_UNDER_APPLIED");
        assertThat(codes(rule.evaluate(in("0.01201", "1"), params))).containsExactly("SEASONING_OVER_APPLIED");
    }

    @Test
    void clumpingRiskComesInAdditionToOverApplied() {
        assertThat(codes(rule.evaluate(in("0.01501", "1"), params))).containsExactlyInAnyOrder("SEASONING_OVER_APPLIED", "CLUMPING_RISK");
        assertThat(codes(rule.evaluate(in("0.015", "1"), params))).containsExactly("SEASONING_OVER_APPLIED");
    }

    @Test
    void badInputAndParamsAreRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("1", "0"), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1", "-5"), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("-1", "100"), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new SeasoningInput(null, BigDecimal.ONE), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1", "100"), Map.of("minGPerKg", 13, "maxGPerKg", 12, "clumpingGPerKg", 15)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("minGPerKg");
        assertThatThrownBy(() -> rule.evaluate(in("1", "100"), Map.of("minGPerKg", 8, "maxGPerKg", 16, "clumpingGPerKg", 15)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxGPerKg");
        assertThatThrownBy(() -> rule.evaluate(in("1", "100"), Map.of("minGPerKg", 8, "maxGPerKg", 12)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("clumpingGPerKg");
    }
}
