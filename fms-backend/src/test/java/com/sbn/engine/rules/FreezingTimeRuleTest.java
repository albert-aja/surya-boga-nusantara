package com.sbn.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.sbn.engine.core.RuleResult;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FreezingTimeRuleTest {

    private final FreezingTimeRule rule = new FreezingTimeRule();

    private static Map<String, Object> params() {
        Map<String, Object> p = new HashMap<>();
        p.put("freezingPointC", -1);
        p.put("targetCoreC", -18);
        p.put("densityKgM3", 1000);
        p.put("latentHeatJPerKg", 250000);
        p.put("conductivityWPerMK", 1.1);
        p.put("filmCoeffWPerM2K", 20);
        p.put("shapeP", 0.5);
        p.put("shapeR", 0.125);
        p.put("slowFactor", 1.25);
        return p;
    }

    private static FreezingInput in(String thickness, String air, String hours, String core) {
        return new FreezingInput(new BigDecimal(thickness), new BigDecimal(air), new BigDecimal(hours), new BigDecimal(core));
    }

    private static double plank(double a, double air) {
        return 1000.0 * 250000.0 / (-1.0 - air) * (0.5 * a / 20.0 + 0.125 * a * a / 1.1) / 3600.0;
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    @Test
    void codeIsFreezingTime() {
        assertThat(rule.code()).isEqualTo("FREEZING_TIME");
    }

    @Test
    void estimateFollowsPlanksEquation() {
        RuleResult r = rule.evaluate(in("0.05", "-30", "4.0", "-19"), params());
        assertThat(r.metrics().get("estimatedHours").doubleValue()).isCloseTo(plank(0.05, -30), within(0.001));
        assertThat(codes(r)).isEmpty();
    }

    @Test
    void aMuchLongerFreezeThanEstimatedIsFlagged() {
        assertThat(codes(rule.evaluate(in("0.05", "-30", "5.0", "-19"), params()))).containsExactly("SLOW_FREEZE_ICE_CRYSTAL_RISK");
    }

    @Test
    void takingExactlyTheAllowedFactorIsNotSlow() {
        double allowed = plank(0.05, -30) * 1.25;
        String hours = BigDecimal.valueOf(allowed).setScale(3, java.math.RoundingMode.FLOOR).toPlainString();
        assertThat(codes(rule.evaluate(in("0.05", "-30", hours, "-19"), params()))).isEmpty();
    }

    @Test
    void coreTemperatureNotReachedIsABlock() {
        RuleResult r = rule.evaluate(in("0.05", "-30", "4.0", "-17"), params());
        assertThat(codes(r)).containsExactly("CORE_TEMP_NOT_REACHED");
        assertThat(codes(rule.evaluate(in("0.05", "-30", "4.0", "-18"), params()))).isEmpty();
    }

    @Test
    void thickerProductTakesMoreThanProportionallyLonger() {
        double thin = rule.evaluate(in("0.05", "-30", "1", "-19"), params()).metrics().get("estimatedHours").doubleValue();
        double thick = rule.evaluate(in("0.10", "-30", "1", "-19"), params()).metrics().get("estimatedHours").doubleValue();
        assertThat(thick).isGreaterThan(thin * 2);
    }

    @Test
    void badInputIsRejected() {
        assertThatThrownBy(() -> rule.evaluate(in("0.05", "-1", "4", "-19"), params())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("air");
        assertThatThrownBy(() -> rule.evaluate(in("0.05", "5", "4", "-19"), params())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(in("0", "-30", "4", "-19"), params())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("thickness");
        assertThatThrownBy(() -> rule.evaluate(in("0.05", "-30", "-1", "-19"), params())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FreezingInput(null, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE), params())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(new FreezingInput(BigDecimal.ONE, new BigDecimal("-30"), null, BigDecimal.ONE), params())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        for (String key : List.of("densityKgM3", "latentHeatJPerKg", "conductivityWPerMK", "filmCoeffWPerM2K", "shapeP", "shapeR")) {
            Map<String, Object> p = params();
            p.put(key, 0);
            assertThatThrownBy(() -> rule.evaluate(in("0.05", "-30", "4", "-19"), p)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
        Map<String, Object> missing = params();
        missing.remove("freezingPointC");
        assertThatThrownBy(() -> rule.evaluate(in("0.05", "-30", "4", "-19"), missing)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("freezingPointC");
        Map<String, Object> slow = params();
        slow.put("slowFactor", 0.9);
        assertThatThrownBy(() -> rule.evaluate(in("0.05", "-30", "4", "-19"), slow)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("slowFactor");
    }
}
