package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BakersPercentRuleTest {

    private final BakersPercentRule rule = new BakersPercentRule();
    private final Map<String, Object> params = Map.of("mixerMaxKg", 20, "hydrationMinPct", 60, "hydrationMaxPct", 70);

    private static BakersLine line(String key, String pct) {
        return new BakersLine(key, new BigDecimal(pct));
    }

    private static List<BakersLine> lines(String water) {
        return List.of(line("water", water), line("salt", "2"), line("yeast", "1"));
    }

    private static BakersInput in(String base, List<BakersLine> lines, String hydrationKey) {
        return new BakersInput(new BigDecimal(base), lines, hydrationKey);
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsBakersPercent() {
        assertThat(rule.code()).isEqualTo("BAKERS_PERCENT");
    }

    @Test
    void scalesMassesAndTotals() {
        RuleResult r = rule.evaluate(in("10", lines("65"), "water"), params);
        assertThat(r.metrics().get("totalMassKg")).isEqualByComparingTo("16.800");
        assertThat(r.metrics().get("mass:water")).isEqualByComparingTo("6.500");
        assertThat(r.metrics().get("mass:salt")).isEqualByComparingTo("0.200");
        assertThat(r.metrics().get("batchesNeeded")).isEqualByComparingTo("1");
        assertThat(r.metrics().get("hydrationPct")).isEqualByComparingTo("65");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void overMixerCapacityBlocksAndCountsBatches() {
        RuleResult r = rule.evaluate(in("10", lines("65"), "water"),
                Map.of("mixerMaxKg", 15, "hydrationMinPct", 60, "hydrationMaxPct", 70));
        assertThat(codes(r)).containsExactly("MIXER_OVER_CAPACITY");
        assertThat(r.metrics().get("batchesNeeded")).isEqualByComparingTo("2");
    }

    @Test
    void hydrationOutsideRangeIsFlaggedAndEdgeIsFine() {
        assertThat(codes(rule.evaluate(in("10", lines("75"), "water"), params))).containsExactly("HYDRATION_OUT_OF_SPEC");
        assertThat(codes(rule.evaluate(in("10", lines("70"), "water"), params))).isEmpty();
        assertThat(codes(rule.evaluate(in("10", lines("59"), "water"), params))).containsExactly("HYDRATION_OUT_OF_SPEC");
    }

    @Test
    void noHydrationKeyMeansNoHydrationCheckOrRangeParams() {
        RuleResult r = rule.evaluate(in("10", lines("90"), null), Map.of("mixerMaxKg", 50));
        assertThat(codes(r)).isEmpty();
        assertThat(r.metrics()).doesNotContainKey("hydrationPct");
    }

    @Test
    void hydrationKeyMustBeAmongLines() {
        assertThatThrownBy(() -> rule.evaluate(in("10", lines("65"), "milk"), params))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("milk");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("0", lines("65"), "water"), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("-1", lines("65"), "water"), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new BakersInput(null, lines("65"), "water"), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new BakersInput(BigDecimal.TEN, null, null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("10", List.of(line("salt", "-2")), null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("10", List.of(line("salt", "2"), line("salt", "3")), null), params))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("10", lines("65"), "water"), Map.of("hydrationMinPct", 60, "hydrationMaxPct", 70)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mixerMaxKg");
        assertThatThrownBy(() -> rule.evaluate(in("10", lines("65"), "water"), Map.of("mixerMaxKg", 0, "hydrationMinPct", 60, "hydrationMaxPct", 70)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mixerMaxKg");
        assertThatThrownBy(() -> rule.evaluate(in("10", lines("65"), "water"), Map.of("mixerMaxKg", 20)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("10", lines("65"), "water"), Map.of("mixerMaxKg", 20, "hydrationMinPct", 80, "hydrationMaxPct", 70)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
