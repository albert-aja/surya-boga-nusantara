package com.sbn.engine.rules;

import com.sbn.engine.core.Flag;
import com.sbn.engine.core.Rule;
import com.sbn.engine.core.RuleParams;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Baker's percentage scaling: line mass = base mass x percent / 100, checked against mixer capacity and hydration limits. */
public class BakersPercentRule implements Rule<BakersInput> {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Override
    public String code() {
        return "BAKERS_PERCENT";
    }

    @Override
    public RuleResult evaluate(BakersInput in, Map<String, Object> params) {
        BigDecimal mixerMax = RuleParams.number(params, "mixerMaxKg");
        if (mixerMax.signum() <= 0) throw new IllegalArgumentException("profile param 'mixerMaxKg' must be > 0");
        if (in.baseMassKg() == null || in.baseMassKg().signum() <= 0) {
            throw new IllegalArgumentException("baseMassKg must be > 0");
        }
        if (in.lines() == null) throw new IllegalArgumentException("lines are required");
        Set<String> seen = new HashSet<>();
        BigDecimal hydrationPct = null;
        for (BakersLine l : in.lines()) {
            if (l == null || l.key() == null || l.key().isBlank() || l.percent() == null || l.percent().signum() < 0) {
                throw new IllegalArgumentException("every line needs a key and a percent >= 0");
            }
            if (!seen.add(l.key())) throw new IllegalArgumentException("duplicate line key " + l.key());
            if (l.key().equals(in.hydrationKey())) hydrationPct = l.percent();
        }
        BigDecimal hydMin = null, hydMax = null;
        if (in.hydrationKey() != null) {
            if (hydrationPct == null) {
                throw new IllegalArgumentException("hydrationKey '" + in.hydrationKey() + "' is not among the lines");
            }
            hydMin = RuleParams.number(params, "hydrationMinPct");
            hydMax = RuleParams.number(params, "hydrationMaxPct");
            if (hydMin.compareTo(hydMax) > 0) throw new IllegalArgumentException("hydrationMinPct must not exceed hydrationMaxPct");
        }

        Map<String, BigDecimal> metrics = new LinkedHashMap<>();
        List<String> steps = new ArrayList<>();
        BigDecimal total = in.baseMassKg();
        for (BakersLine l : in.lines()) {
            BigDecimal mass = in.baseMassKg().multiply(l.percent()).divide(HUNDRED, 3, RoundingMode.HALF_UP);
            metrics.put("mass:" + l.key(), mass);
            total = total.add(mass);
            steps.add(l.key() + " = " + in.baseMassKg() + " kg x " + l.percent() + " / 100 = " + mass + " kg");
        }
        total = total.setScale(3, RoundingMode.HALF_UP);
        metrics.put("totalMassKg", total);
        metrics.put("batchesNeeded", total.divide(mixerMax, 0, RoundingMode.CEILING));
        steps.add("total = " + total + " kg; mixer max " + mixerMax + " kg");

        List<Flag> flags = new ArrayList<>();
        if (total.compareTo(mixerMax) > 0) flags.add(new Flag("MIXER_OVER_CAPACITY", Severity.BLOCK));
        if (hydrationPct != null) {
            metrics.put("hydrationPct", hydrationPct);
            if (hydrationPct.compareTo(hydMin) < 0 || hydrationPct.compareTo(hydMax) > 0) {
                flags.add(new Flag("HYDRATION_OUT_OF_SPEC", Severity.WARN));
            }
            steps.add("hydration " + hydrationPct + "% vs [" + hydMin + ", " + hydMax + "]");
        }
        return new RuleResult(metrics, flags, steps);
    }
}
