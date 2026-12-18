package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PuSterilityRuleTest {

    private static final Instant T0 = Instant.parse("2026-12-18T00:00:00Z");
    private final PuSterilityRule rule = new PuSterilityRule();
    private final Map<String, Object> params = Map.of("refTempC", 60, "zC", 10, "targetPu", 100);

    private static TempReading r(long minutes, String temp) {
        return new TempReading(T0.plusSeconds(minutes * 60), new BigDecimal(temp));
    }

    private static List<String> codes(RuleResult res) {
        return res.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsPuSterility() {
        assertThat(rule.code()).isEqualTo("PU_STERILITY");
    }

    @Test
    void holdingTenDegreesAboveReferenceGivesTenTimesTheMinutes() {
        RuleResult res = rule.evaluate(new ThermalInput(List.of(r(0, "70"), r(10, "70"))), params);
        assertThat(res.metrics().get("pu")).isEqualByComparingTo("100.00");
        assertThat(codes(res)).containsExactly("KILL_STEP_VERIFIED");
    }

    @Test
    void referenceTemperatureGivesOnePuPerMinuteAndIsUnderProcessed() {
        RuleResult res = rule.evaluate(new ThermalInput(List.of(r(0, "60"), r(30, "60"))), params);
        assertThat(res.metrics().get("pu")).isEqualByComparingTo("30.00");
        assertThat(codes(res)).containsExactly("UNDER_PROCESSED_HOLD");
    }

    @Test
    void aRampUsesTheTrapezoidOfLethalRates() {
        RuleResult res = rule.evaluate(new ThermalInput(List.of(r(0, "60"), r(10, "70"))), params);
        assertThat(res.metrics().get("pu")).isEqualByComparingTo("55.00");
    }

    @Test
    void overProcessingIsFlaggedAlongsideVerification() {
        Map<String, Object> p = Map.of("refTempC", 60, "zC", 10, "targetPu", 100, "maxPu", 150);
        RuleResult res = rule.evaluate(new ThermalInput(List.of(r(0, "70"), r(20, "70"))), p);
        assertThat(codes(res)).containsExactlyInAnyOrder("KILL_STEP_VERIFIED", "OVER_PROCESSED_QUALITY_LOSS");
        assertThat(codes(rule.evaluate(new ThermalInput(List.of(r(0, "70"), r(15, "70"))), p))).containsExactly("KILL_STEP_VERIFIED");
    }

    @Test
    void puExactlyAtTargetIsVerified() {
        Map<String, Object> p = Map.of("refTempC", 60, "zC", 10, "targetPu", 100);
        assertThat(codes(rule.evaluate(new ThermalInput(List.of(r(0, "70"), r(10, "70"))), p))).containsExactly("KILL_STEP_VERIFIED");
    }

    @Test
    void oneReadingHasNoDurationSoItIsUnderProcessed() {
        RuleResult res = rule.evaluate(new ThermalInput(List.of(r(0, "80"))), params);
        assertThat(res.metrics().get("pu")).isEqualByComparingTo("0.00");
        assertThat(codes(res)).containsExactly("UNDER_PROCESSED_HOLD");
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(new ThermalInput(null), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new ThermalInput(List.of()), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new ThermalInput(List.of(r(10, "70"), r(0, "70"))), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new ThermalInput(List.of(r(5, "70"), r(5, "71"))), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new ThermalInput(Arrays.asList(r(0, "70"), null)), params)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new ThermalInput(List.of(new TempReading(T0, null), r(5, "70"))), params))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        ThermalInput in = new ThermalInput(List.of(r(0, "70"), r(10, "70")));
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("refTempC", 60, "zC", 0, "targetPu", 100))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("zC");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("refTempC", 60, "zC", 10, "targetPu", 0))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("targetPu");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("zC", 10, "targetPu", 100))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("refTempC");
        assertThatThrownBy(() -> rule.evaluate(in, Map.of("refTempC", 60, "zC", 10, "targetPu", 100, "maxPu", 50)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxPu");
    }

    @Test
    void aPuJustUnderTheTargetIsNotRoundedUpIntoAPass() {
        Map<String, Object> p = Map.of("refTempC", 60, "zC", 10, "targetPu", 100);
        // 60 C for 99.999 minutes gives PU 99.999 (rounds to 100.00 at 2 dp)
        RuleResult res = rule.evaluate(new ThermalInput(List.of(
                new TempReading(T0, new java.math.BigDecimal("60")), new TempReading(T0.plusMillis(5_999_940), new java.math.BigDecimal("60")))), p);
        assertThat(codes(res)).containsExactly("UNDER_PROCESSED_HOLD");
    }
}
