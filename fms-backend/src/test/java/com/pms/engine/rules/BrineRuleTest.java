package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BrineRuleTest {

    private final BrineRule rule = new BrineRule();
    private final Map<String, Object> params = Map.of("saltMinPct", 2.0, "nitriteMaxPpm", 150);

    private static BrineInput in(String salt, String water, String productWater, String nitrite) {
        return new BrineInput(new BigDecimal(salt), new BigDecimal(water), productWater == null ? null : new BigDecimal(productWater),
                nitrite == null ? null : new BigDecimal(nitrite));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsBrine() {
        assertThat(rule.code()).isEqualTo("BRINE");
    }

    @Test
    void saltExactlyAtTheMinimumIsFine() {
        RuleResult r = rule.evaluate(in("2", "90", "8", null), params);
        assertThat(r.metrics().get("finalSaltPct")).isEqualByComparingTo("2.000");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void underSaltedIsABlock() {
        RuleResult r = rule.evaluate(in("1.9", "90", "8", null), params);
        assertThat(r.metrics().get("finalSaltPct")).isEqualByComparingTo("1.902");
        assertThat(codes(r)).containsExactly("UNDER_SALTED_SPOILAGE_RISK");
    }

    @Test
    void nitriteAtTheLimitPassesAndAboveItBlocks() {
        assertThat(codes(rule.evaluate(in("3", "90", "8", "150"), params))).isEmpty();
        assertThat(codes(rule.evaluate(in("3", "90", "8", "151"), params))).containsExactly("NITRITE_LIMIT_EXCEEDED");
    }

    @Test
    void bothProblemsAreReported() {
        assertThat(codes(rule.evaluate(in("1", "90", "8", "200"), params))).containsExactlyInAnyOrder("UNDER_SALTED_SPOILAGE_RISK", "NITRITE_LIMIT_EXCEEDED");
    }

    @Test
    void noNitriteReadingMeansNoNitriteCheckAndNoParamNeeded() {
        assertThat(codes(rule.evaluate(in("3", "90", null, null), Map.of("saltMinPct", 2.0)))).isEmpty();
    }

    @Test
    void nitriteGivenButNoLimitIsAParamError() {
        assertThatThrownBy(() -> rule.evaluate(in("3", "90", "8", "100"), Map.of("saltMinPct", 2.0)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("nitriteMaxPpm");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("0", "0", "0", null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("-1", "90", "8", null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1", "-90", "8", null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1", "90", "-8", null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("3", "90", "8", "-1"), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new BrineInput(null, BigDecimal.ONE, null, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("3", "90", "8", null), Map.of())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("saltMinPct");
    }
}
