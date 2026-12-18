package com.pms.engine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.core.RuleResult;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CipVerifyRuleTest {

    private final CipVerifyRule rule = new CipVerifyRule();

    private static Map<String, Object> params() {
        Map<String, Object> p = new HashMap<>();
        p.put("washMinMinutes", 10);
        p.put("rinseMinMinutes", 5);
        p.put("sanitizeMinMinutes", 5);
        p.put("washMinTempC", 60);
        p.put("sanitizeMinTempC", 80);
        p.put("washConcMinPct", 0.5);
        p.put("washConcMaxPct", 2.0);
        p.put("sanitizeConcMinPct", 0.01);
        p.put("sanitizeConcMaxPct", 0.02);
        p.put("minFlowLpm", 20);
        return p;
    }

    private static CipStep step(String stage, String minutes, String temp, String conc, String flow) {
        return new CipStep(stage, new BigDecimal(minutes), new BigDecimal(temp), new BigDecimal(conc), new BigDecimal(flow));
    }

    private static List<CipStep> goodCycle() {
        return new ArrayList<>(List.of(step("WASH", "10", "60", "1.0", "25"), step("RINSE", "5", "40", "0", "25"), step("SANITIZE", "5", "80", "0.015", "25")));
    }

    private static List<String> codes(RuleResult r) {
        return r.flags().stream().map(f -> f.code()).toList();
    }

    private RuleResult run(List<CipStep> steps) {
        return rule.evaluate(new CipInput(steps), params());
    }

    private static List<CipStep> replace(String stage, CipStep with) {
        List<CipStep> steps = goodCycle();
        steps.removeIf(s -> s.stage().equalsIgnoreCase(stage));
        steps.add(with);
        return steps;
    }

    @Test
    void codeIsCipVerify() {
        assertThat(rule.code()).isEqualTo("CIP_VERIFY");
    }

    @Test
    void aGoodCycleIsVerifiedAtTheExactLimits() {
        RuleResult r = run(goodCycle());
        assertThat(codes(r)).containsExactly("CIP_VERIFIED");
        assertThat(r.metrics().get("failedChecks")).isEqualByComparingTo("0");
    }

    @Test
    void eachMissedLimitFailsTheCycle() {
        assertThat(codes(run(replace("WASH", step("WASH", "9", "60", "1.0", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("WASH", step("WASH", "10", "59", "1.0", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("WASH", step("WASH", "10", "60", "0.4", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("WASH", step("WASH", "10", "60", "2.1", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("RINSE", step("RINSE", "4", "40", "0", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("RINSE", step("RINSE", "5", "40", "0", "19"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("SANITIZE", step("SANITIZE", "5", "79", "0.015", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("SANITIZE", step("SANITIZE", "5", "80", "0.009", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("SANITIZE", step("SANITIZE", "5", "80", "0.021", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(codes(run(replace("SANITIZE", step("SANITIZE", "4", "80", "0.015", "25"))))).containsExactly("CIP_FAILED_RESANITIZE");
    }

    @Test
    void aMissingStageIsAFailedCheckNamedInTheSteps() {
        List<CipStep> steps = goodCycle();
        steps.removeIf(s -> s.stage().equals("RINSE"));
        RuleResult r = run(steps);
        assertThat(codes(r)).containsExactly("CIP_FAILED_RESANITIZE");
        assertThat(r.steps()).anyMatch(s -> s.contains("RINSE") && s.toLowerCase().contains("missing"));
    }

    @Test
    void failedChecksAreCounted() {
        List<CipStep> steps = replace("WASH", step("WASH", "9", "50", "1.0", "10"));
        assertThat(run(steps).metrics().get("failedChecks")).isEqualByComparingTo("3");
    }

    @Test
    void stageNamesAreCaseInsensitive() {
        List<CipStep> steps = new ArrayList<>(List.of(step("wash", "10", "60", "1.0", "25"), step("Rinse", "5", "40", "0", "25"), step("sanitize", "5", "80", "0.015", "25")));
        assertThat(codes(run(steps))).containsExactly("CIP_VERIFIED");
    }

    @Test
    void badInputIsRejected() {
        List<CipStep> dup = goodCycle();
        dup.add(step("WASH", "10", "60", "1.0", "25"));
        assertThatThrownBy(() -> run(dup)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("WASH");
        assertThatThrownBy(() -> run(List.of(step("POLISH", "10", "60", "1", "25")))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(Arrays.asList(step("WASH", "10", "60", "1", "25"), null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(List.of(new CipStep("WASH", null, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(List.of(step("WASH", "-1", "60", "1", "25")))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(List.of(step("WASH", "10", "60", "-1", "25")))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> run(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rule.evaluate(null, params())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badParamsAreRejected() {
        for (String key : List.of("washMinMinutes", "rinseMinMinutes", "sanitizeMinMinutes", "washMinTempC", "sanitizeMinTempC", "washConcMinPct",
                "washConcMaxPct", "sanitizeConcMinPct", "sanitizeConcMaxPct", "minFlowLpm")) {
            Map<String, Object> p = params();
            p.remove(key);
            assertThatThrownBy(() -> rule.evaluate(new CipInput(goodCycle()), p)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
        Map<String, Object> range = params();
        range.put("washConcMinPct", 3.0);
        assertThatThrownBy(() -> rule.evaluate(new CipInput(goodCycle()), range)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("washConc");
        Map<String, Object> range2 = params();
        range2.put("sanitizeConcMinPct", 0.5);
        assertThatThrownBy(() -> rule.evaluate(new CipInput(goodCycle()), range2)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sanitizeConc");
    }
}
