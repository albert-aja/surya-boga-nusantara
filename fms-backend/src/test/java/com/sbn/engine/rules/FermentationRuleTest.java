package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FermentationRuleTest {

    private static final Instant T0 = Instant.parse("2026-12-18T00:00:00Z");
    private final FermentationRule rule = new FermentationRule();

    private static Map<String, Object> params() {
        Map<String, Object> p = new HashMap<>();
        p.put("targetTempC", 30);
        p.put("tempToleranceC", 2);
        p.put("lagHours", 6);
        p.put("activeBrixDropPerHour", 0.2);
        p.put("targetPh", 4.4);
        p.put("overAcidPh", 3.6);
        p.put("harvestStartHours", 48);
        p.put("harvestEndHours", 96);
        p.put("anomalyBrixRise", 0.3);
        p.put("anomalyPhRise", 0.2);
        return p;
    }

    private static Instant h(double hours) {
        return T0.plusMillis(Math.round(hours * 3_600_000));
    }

    private static FermentReading r(double hours, String brix, String ph, String temp) {
        return new FermentReading(h(hours), new BigDecimal(brix), new BigDecimal(ph), new BigDecimal(temp));
    }

    private RuleResult run(double asOfHours, FermentReading... readings) {
        return rule.evaluate(new FermentInput(List.of(readings), h(asOfHours)), params());
    }

    private static List<String> codes(RuleResult res) {
        return res.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsFermentation() {
        assertThat(rule.code()).isEqualTo("FERMENTATION");
    }

    @Test
    void earlyWithNoActivityIsLag() {
        RuleResult res = run(3, r(0, "10", "6.0", "30"));
        assertThat(codes(res)).containsExactly("STAGE_LAG");
        assertThat(res.metrics()).doesNotContainKey("brixDropRatePerHour");
        assertThat(res.metrics().get("elapsedHours")).isEqualByComparingTo("3.00");
    }

    @Test
    void fastSugarDropIsActive() {
        RuleResult res = run(2, r(0, "10", "5.0", "30"), r(2, "9", "5.0", "30"));
        assertThat(codes(res)).containsExactly("STAGE_ACTIVE");
        assertThat(res.metrics().get("brixDropRatePerHour")).isEqualByComparingTo("0.500");
    }

    @Test
    void aDropExactlyAtTheActiveRateCountsAsActive() {
        assertThat(codes(run(1, r(0, "10", "5.0", "30"), r(1, "9.8", "5.0", "30")))).containsExactly("STAGE_ACTIVE");
    }

    @Test
    void slowSugarDropWithTargetPhReachedIsConditioning() {
        assertThat(codes(run(2, r(0, "10", "5.0", "30"), r(2, "9.9", "4.3", "30")))).containsExactly("STAGE_CONDITIONING");
    }

    @Test
    void noProgressAfterTheLagWindowIsStuck() {
        RuleResult res = run(20, r(0, "10", "5.5", "30"), r(20, "10", "5.5", "30"));
        assertThat(codes(res)).containsExactly("STUCK_FERMENTATION");
        assertThat(res.flags().get(0).severity()).isEqualTo(Severity.BLOCK);
    }

    @Test
    void theLagWindowEndsExactlyAtLagHours() {
        assertThat(codes(run(6, r(0, "10", "6.0", "30")))).containsExactly("STAGE_LAG");
        assertThat(codes(run(6.001, r(0, "10", "6.0", "30")))).containsExactly("STUCK_FERMENTATION");
    }

    @Test
    void harvestWindowOpensWhenPhIsReachedInsideTheWindow() {
        assertThat(codes(run(60, r(0, "10", "5.0", "30"), r(60, "8", "4.3", "30"))))
                .containsExactlyInAnyOrder("STAGE_CONDITIONING", "HARVEST_WINDOW_OPEN");
    }

    @Test
    void reachingTargetPhBeforeTheWindowGivesNoHarvestFlag() {
        assertThat(codes(run(40, r(0, "10", "5.0", "30"), r(40, "8", "4.3", "30")))).containsExactly("STAGE_CONDITIONING");
    }

    @Test
    void pastTheWindowIsMissed() {
        assertThat(codes(run(100, r(0, "10", "5.0", "30"), r(100, "8", "4.3", "30"))))
                .containsExactlyInAnyOrder("STAGE_CONDITIONING", "HARVEST_WINDOW_MISSED");
    }

    @Test
    void temperatureDriftIsJudgedOnTheLastReadingWithAToleranceBand() {
        assertThat(codes(run(1, r(0, "10", "6.0", "32.5")))).containsExactlyInAnyOrder("STAGE_LAG", "TEMP_DRIFT_WARM");
        assertThat(codes(run(1, r(0, "10", "6.0", "32.0")))).containsExactly("STAGE_LAG");
        assertThat(codes(run(1, r(0, "10", "6.0", "28.0")))).containsExactly("STAGE_LAG");
        assertThat(codes(run(1, r(0, "10", "6.0", "27.5")))).containsExactlyInAnyOrder("STAGE_LAG", "TEMP_DRIFT_COOL");
    }

    @Test
    void tooLowPhRaisesOverAcidificationWhateverTheStage() {
        assertThat(codes(run(2, r(0, "10", "3.5", "30"), r(2, "9", "3.5", "30")))).containsExactlyInAnyOrder("STAGE_ACTIVE", "OVER_ACIDIFICATION_RISK");
    }

    @Test
    void risingSugarOrPhBetweenReadingsIsAnAnomaly() {
        assertThat(codes(run(2, r(0, "10", "5.0", "30"), r(2, "10.4", "5.0", "30")))).containsExactlyInAnyOrder("STAGE_LAG", "CONTAMINATION_OR_ANOMALY");
        assertThat(codes(run(2, r(0, "10", "5.0", "30"), r(2, "10", "5.3", "30")))).containsExactlyInAnyOrder("STAGE_LAG", "CONTAMINATION_OR_ANOMALY");
        assertThat(codes(run(2, r(0, "10", "5.0", "30"), r(2, "10.3", "5.2", "30")))).containsExactly("STAGE_LAG");
    }

    @Test
    void exactlyOneStageFlagIsRaisedInEveryCase() {
        List<String> stages = List.of("STAGE_LAG", "STAGE_ACTIVE", "STAGE_CONDITIONING", "STUCK_FERMENTATION");
        List<RuleResult> results = List.of(
                run(3, r(0, "10", "6.0", "30")),
                run(2, r(0, "10", "5.0", "30"), r(2, "9", "5.0", "30")),
                run(2, r(0, "10", "5.0", "30"), r(2, "9.9", "4.3", "30")),
                run(20, r(0, "10", "5.5", "30"), r(20, "10", "5.5", "30")));
        for (RuleResult res : results) assertThat(codes(res).stream().filter(stages::contains)).hasSize(1);
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> run(5, r(2, "10", "5", "30"), r(1, "9", "5", "30"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(5, r(1, "10", "5", "30"), r(1, "9", "5", "30"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(1, r(0, "10", "5", "30"), r(2, "9", "5", "30"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FermentInput(null, h(1)), params())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FermentInput(List.of(), h(1)), params())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FermentInput(List.of(r(0, "10", "5", "30")), null), params())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FermentInput(Arrays.asList(r(0, "10", "5", "30"), null), h(1)), params())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FermentInput(List.of(new FermentReading(h(0), null, BigDecimal.ONE, BigDecimal.ONE)), h(1)), params()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        FermentInput in = new FermentInput(List.of(r(0, "10", "5", "30")), h(1));
        Map<String, Object> missing = params();
        missing.remove("lagHours");
        assertThatThrownBy(() -> rule.evaluate(in, missing)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("lagHours");
        Map<String, Object> acid = params();
        acid.put("overAcidPh", 4.4);
        assertThatThrownBy(() -> rule.evaluate(in, acid)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("overAcidPh");
        Map<String, Object> window = params();
        window.put("harvestStartHours", 100);
        assertThatThrownBy(() -> rule.evaluate(in, window)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("harvest");
        Map<String, Object> active = params();
        active.put("activeBrixDropPerHour", 0);
        assertThatThrownBy(() -> rule.evaluate(in, active)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("activeBrixDropPerHour");
        Map<String, Object> tol = params();
        tol.put("tempToleranceC", -1);
        assertThatThrownBy(() -> rule.evaluate(in, tol)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tempToleranceC");
    }

    @Test
    void aDropJustUnderTheActiveRateIsNotRoundedUpToActive() {
        RuleResult res = run(3, r(0, "10", "6.0", "30"), r(1, "9.80004", "6.0", "30"));
        assertThat(codes(res)).containsExactly("STAGE_LAG");
    }

    @Test
    void readingsLessThanAMillisecondApartDoNotCrash() {
        Instant a = T0, b = T0.plusNanos(500_000);
        RuleResult res = rule.evaluate(new FermentInput(List.of(
                new FermentReading(a, new BigDecimal("10"), new BigDecimal("5.0"), new BigDecimal("30")),
                new FermentReading(b, new BigDecimal("9.9"), new BigDecimal("5.0"), new BigDecimal("30"))), b), params());
        assertThat(codes(res)).containsExactly("STAGE_ACTIVE");
    }
}
