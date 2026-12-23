package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MoistureCurveRuleTest {

    private static final Instant T0 = Instant.parse("2026-12-17T00:00:00Z");
    private final MoistureCurveRule rule = new MoistureCurveRule();
    private final Map<String, Object> params = Map.of("targetLossPct", 12, "overDryMarginPct", 3, "maxRatePctPerHour", 8);

    private static WeightPoint p(long minutes, String kg) {
        return new WeightPoint(T0.plusSeconds(minutes * 60), new BigDecimal(kg));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    private RuleResult run(WeightPoint... pts) {
        return rule.evaluate(new MoistureInput(List.of(pts)), params);
    }

    @Test
    void codeIsMoistureCurve() {
        assertThat(rule.code()).isEqualTo("MOISTURE_CURVE");
    }

    @Test
    void midBakeReportsLossRateAndProjection() {
        RuleResult r = run(p(0, "10.000"), p(120, "9.000"));
        assertThat(r.metrics().get("lossPct")).isEqualByComparingTo("10.00");
        assertThat(r.metrics().get("ratePctPerHour")).isEqualByComparingTo("5.00");
        assertThat(r.metrics().get("projectedMinutesToTarget")).isEqualByComparingTo("24");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void targetAndMarginEdges() {
        RuleResult hit = run(p(0, "10.000"), p(120, "8.800"));
        assertThat(codes(hit)).containsExactly("TARGET_DRYNESS_HIT");
        assertThat(hit.metrics()).doesNotContainKey("projectedMinutesToTarget");
        assertThat(codes(run(p(0, "10.000"), p(120, "8.500")))).containsExactly("TARGET_DRYNESS_HIT");
        assertThat(codes(run(p(0, "10.000"), p(120, "8.400")))).containsExactly("OVER_DRYING_YIELD_LOSS");
    }

    @Test
    void fastInitialDryingRaisesCaseHardeningRisk() {
        RuleResult r = run(p(0, "10.000"), p(30, "9.000"));
        assertThat(r.metrics().get("ratePctPerHour")).isEqualByComparingTo("20.00");
        assertThat(codes(r)).containsExactly("CASE_HARDENING_RISK");
    }

    @Test
    void singlePointHasNoLossRateOrFlags() {
        RuleResult r = run(p(0, "10.000"));
        assertThat(r.metrics().get("lossPct")).isEqualByComparingTo("0.00");
        assertThat(r.metrics()).doesNotContainKey("ratePctPerHour");
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void noWeightChangeMeansZeroRateAndNoProjection() {
        RuleResult r = run(p(0, "10.000"), p(60, "10.000"));
        assertThat(r.metrics().get("lossPct")).isEqualByComparingTo("0.00");
        assertThat(r.metrics().get("ratePctPerHour")).isEqualByComparingTo("0.00");
        assertThat(r.metrics()).doesNotContainKey("projectedMinutesToTarget");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new MoistureInput(List.of()), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new MoistureInput(null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(p(0, "10.000"), p(60, "0"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(p(60, "10.000"), p(0, "9.000"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(p(0, "10.000"), p(60, "9.000"), p(60, "8.900"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(p(0, "10.000"), p(60, "10.500")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("weight must not rise above the first reading");
        assertThatThrownBy(() -> rule.evaluate(new MoistureInput(java.util.Arrays.asList(p(0, "10"), null)), params))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        MoistureInput in = new MoistureInput(List.of(p(0, "10.000")));
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("overDryMarginPct", 3, "maxRatePctPerHour", 8)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("targetLossPct");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("targetLossPct", 0, "overDryMarginPct", 3, "maxRatePctPerHour", 8)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("targetLossPct");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("targetLossPct", 12, "overDryMarginPct", -1, "maxRatePctPerHour", 8)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("overDryMarginPct");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("targetLossPct", 12, "overDryMarginPct", 3)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxRatePctPerHour");
    }

    @Test
    void readingsLessThanASecondApartDoNotBlowUp() {
        WeightPoint a = new WeightPoint(T0, new BigDecimal("10.000"));
        WeightPoint b = new WeightPoint(T0.plusMillis(200), new BigDecimal("9.990"));
        RuleResult r = rule.evaluate(new MoistureInput(List.of(a, b)), params);
        assertThat(r.metrics()).containsKey("ratePctPerHour");
        assertThat(codes(r)).contains("CASE_HARDENING_RISK");
        WeightPoint c = new WeightPoint(T0.plusNanos(1), new BigDecimal("9.999"));
        assertThat(rule.evaluate(new MoistureInput(List.of(a, c)), params).metrics()).containsKey("lossPct");
    }
}
