package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.Rule;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Clean-in-place verification: each stage ran long enough, hot enough, at the right concentration and flow. */
public class CipVerifyRule implements Rule<CipInput> {

    private static final List<String> STAGES = List.of("WASH", "RINSE", "SANITIZE");

    @Override
    public String code() {
        return "CIP_VERIFY";
    }

    @Override
    public RuleResult evaluate(CipInput in, Map<String, Object> params) {
        BigDecimal washMin = nonNegative(params, "washMinMinutes"), rinseMin = nonNegative(params, "rinseMinMinutes"),
                sanitizeMin = nonNegative(params, "sanitizeMinMinutes");
        BigDecimal washTemp = RuleParams.number(params, "washMinTempC"), sanitizeTemp = RuleParams.number(params, "sanitizeMinTempC");
        BigDecimal washConcMin = nonNegative(params, "washConcMinPct"), washConcMax = nonNegative(params, "washConcMaxPct");
        BigDecimal sanConcMin = nonNegative(params, "sanitizeConcMinPct"), sanConcMax = nonNegative(params, "sanitizeConcMaxPct");
        BigDecimal minFlow = nonNegative(params, "minFlowLpm");
        if (washConcMin.compareTo(washConcMax) > 0) throw new IllegalArgumentException("washConcMinPct must not exceed washConcMaxPct");
        if (sanConcMin.compareTo(sanConcMax) > 0) throw new IllegalArgumentException("sanitizeConcMinPct must not exceed sanitizeConcMaxPct");

        if (in == null || in.steps() == null || in.steps().isEmpty()) throw new IllegalArgumentException("at least one CIP step is required");
        Map<String, CipStep> byStage = new LinkedHashMap<>();
        for (CipStep s : in.steps()) {
            if (s == null || s.stage() == null || s.durationMin() == null || s.avgTempC() == null || s.concentrationPct() == null || s.flowLpm() == null) {
                throw new IllegalArgumentException("every CIP step needs a stage, duration, temperature, concentration and flow");
            }
            String stage = s.stage().trim().toUpperCase(Locale.ROOT);
            if (!STAGES.contains(stage)) throw new IllegalArgumentException("unknown CIP stage '" + s.stage() + "' (use WASH, RINSE or SANITIZE)");
            if (s.durationMin().signum() < 0 || s.concentrationPct().signum() < 0 || s.flowLpm().signum() < 0) {
                throw new IllegalArgumentException("duration, concentration and flow must be >= 0");
            }
            if (byStage.put(stage, s) != null) throw new IllegalArgumentException("stage " + stage + " appears more than once");
        }

        List<String> steps = new ArrayList<>();
        int failed = 0;
        for (String stage : STAGES) {
            CipStep s = byStage.get(stage);
            if (s == null) {
                failed++;
                steps.add("FAIL " + stage + ": stage is missing");
                continue;
            }
            BigDecimal minMinutes = stage.equals("WASH") ? washMin : stage.equals("RINSE") ? rinseMin : sanitizeMin;
            failed += check(steps, stage + " duration " + s.durationMin() + " min >= " + minMinutes, s.durationMin().compareTo(minMinutes) >= 0);
            failed += check(steps, stage + " flow " + s.flowLpm() + " L/min >= " + minFlow, s.flowLpm().compareTo(minFlow) >= 0);
            if (stage.equals("WASH")) {
                failed += check(steps, "WASH temperature " + s.avgTempC() + " >= " + washTemp, s.avgTempC().compareTo(washTemp) >= 0);
                failed += check(steps, "WASH concentration " + s.concentrationPct() + " in [" + washConcMin + ", " + washConcMax + "]",
                        s.concentrationPct().compareTo(washConcMin) >= 0 && s.concentrationPct().compareTo(washConcMax) <= 0);
            } else if (stage.equals("SANITIZE")) {
                failed += check(steps, "SANITIZE temperature " + s.avgTempC() + " >= " + sanitizeTemp, s.avgTempC().compareTo(sanitizeTemp) >= 0);
                failed += check(steps, "SANITIZE concentration " + s.concentrationPct() + " in [" + sanConcMin + ", " + sanConcMax + "]",
                        s.concentrationPct().compareTo(sanConcMin) >= 0 && s.concentrationPct().compareTo(sanConcMax) <= 0);
            }
        }
        Flag flag = failed == 0 ? new Flag("CIP_VERIFIED", Severity.INFO) : new Flag("CIP_FAILED_RESANITIZE", Severity.BLOCK);
        return new RuleResult(Map.of("failedChecks", BigDecimal.valueOf(failed)), List.of(flag), steps);
    }

    private static int check(List<String> steps, String text, boolean ok) {
        steps.add((ok ? "ok   " : "FAIL ") + text);
        return ok ? 0 : 1;
    }

    private static BigDecimal nonNegative(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() < 0) throw new IllegalArgumentException("profile param '" + key + "' must be >= 0");
        return v;
    }
}
