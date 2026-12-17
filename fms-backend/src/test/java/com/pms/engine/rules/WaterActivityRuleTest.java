package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WaterActivityRuleTest {

    private final WaterActivityRule rule = new WaterActivityRule();
    private final Map<String, Object> params = Map.of("shelfStableBelow", 0.60, "moldRiskMax", 0.85, "moistureMaxPct", 12);

    private static WaterActivityInput in(String aw, String moisture) {
        return new WaterActivityInput(new BigDecimal(aw), moisture == null ? null : new BigDecimal(moisture));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsWaterActivity() {
        assertThat(rule.code()).isEqualTo("WATER_ACTIVITY");
    }

    @Test
    void bandsAndEdges() {
        assertThat(codes(rule.evaluate(in("0.59", null), params))).containsExactly("SAFE_DRY_STORAGE");
        assertThat(codes(rule.evaluate(in("0.60", null), params))).containsExactly("MOLD_RISK_HIGH");
        assertThat(codes(rule.evaluate(in("0.85", null), params))).containsExactly("MOLD_RISK_HIGH");
        RuleResult high = rule.evaluate(in("0.86", null), params);
        assertThat(codes(high)).containsExactly("REQUIRES_REDRYING");
        assertThat(high.flags().get(0).severity()).isEqualTo(Severity.BLOCK);
        assertThat(high.metrics().get("aw")).isEqualByComparingTo("0.86");
    }

    @Test
    void moistureOverLimitAlsoRequiresRedrying() {
        assertThat(codes(rule.evaluate(in("0.50", "14"), params)))
                .containsExactlyInAnyOrder("SAFE_DRY_STORAGE", "REQUIRES_REDRYING");
        assertThat(codes(rule.evaluate(in("0.50", "12"), params))).containsExactly("SAFE_DRY_STORAGE");
    }

    @Test
    void missingMoistureOrMissingMoistureLimitIsFine() {
        assertThat(codes(rule.evaluate(in("0.50", null), params))).containsExactly("SAFE_DRY_STORAGE");
        assertThat(codes(rule.evaluate(in("0.50", "99"), Map.of("shelfStableBelow", 0.60, "moldRiskMax", 0.85))))
                .containsExactly("SAFE_DRY_STORAGE");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new WaterActivityInput(null, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("-0.1", null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("1.1", null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("0.5", null), Map.of("shelfStableBelow", 0.9, "moldRiskMax", 0.8)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("0.5", null), Map.of("moldRiskMax", 0.8)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("shelfStableBelow");
    }

    @Test
    void bothBandAndMoistureFailingRaisesRedryingOnce() {
        assertThat(codes(rule.evaluate(in("0.90", "14"), params))).containsExactly("REQUIRES_REDRYING");
    }
}
