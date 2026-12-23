package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FryingOilRuleTest {

    private final FryingOilRule rule = new FryingOilRule();
    private final Map<String, Object> params = Map.of("tpmFilterPct", 18, "tpmDiscardPct", 24, "ffaFilterPct", 1.5, "ffaDiscardPct", 2.5,
            "maxHours", 40, "maxBatches", 30);

    private static FryingOilInput in(String tpm, String ffa, String hours, int batches) {
        return new FryingOilInput(new BigDecimal(tpm), new BigDecimal(ffa), new BigDecimal(hours), batches);
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsFryingOil() {
        assertThat(rule.code()).isEqualTo("FRYING_OIL");
    }

    @Test
    void freshOilHasNoFlags() {
        assertThat(codes(rule.evaluate(in("10", "0.5", "5", 3), params))).isEmpty();
    }

    @Test
    void anyFilterTriggerAsksForFiltering() {
        assertThat(codes(rule.evaluate(in("18", "0.5", "5", 3), params))).containsExactly("OIL_FILTER_NEEDED");
        assertThat(codes(rule.evaluate(in("10", "1.5", "5", 3), params))).containsExactly("OIL_FILTER_NEEDED");
        assertThat(codes(rule.evaluate(in("10", "0.5", "40", 3), params))).containsExactly("OIL_FILTER_NEEDED");
        assertThat(codes(rule.evaluate(in("10", "0.5", "5", 30), params))).containsExactly("OIL_FILTER_NEEDED");
    }

    @Test
    void discardLimitsAreMandatoryAndReplaceTheFilterFlag() {
        assertThat(codes(rule.evaluate(in("24", "0.5", "5", 3), params))).containsExactly("OIL_DISCARD_MANDATORY");
        assertThat(codes(rule.evaluate(in("18", "2.5", "5", 3), params))).containsExactly("OIL_DISCARD_MANDATORY");
    }

    @Test
    void optionalLimitsAreIgnoredWhenAbsent() {
        Map<String, Object> p = Map.of("tpmFilterPct", 18, "tpmDiscardPct", 24, "ffaFilterPct", 1.5, "ffaDiscardPct", 2.5);
        assertThat(codes(rule.evaluate(in("10", "0.5", "500", 900), p))).isEmpty();
    }

    @Test
    void badInputAndParamsAreRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("-1", "0.5", "5", 3), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("10", "-0.1", "5", 3), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("10", "0.5", "-5", 3), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("10", "0.5", "5", -1), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FryingOilInput(null, BigDecimal.ONE, BigDecimal.ONE, 1), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("10", "0.5", "5", 3),
                Map.of("tpmFilterPct", 30, "tpmDiscardPct", 24, "ffaFilterPct", 1.5, "ffaDiscardPct", 2.5))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tpm");
        assertThatThrownBy(() -> rule.evaluate(in("10", "0.5", "5", 3), Map.of("tpmFilterPct", 18, "tpmDiscardPct", 24, "ffaFilterPct", 1.5)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ffaDiscardPct");
    }
}
