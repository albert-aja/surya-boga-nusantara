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
import java.util.Map;

/** Modified atmosphere packaging: residual oxygen limit, CO2 band, and the seal leak test result. */
public class MapGasRule implements Rule<MapGasInput> {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Override
    public String code() {
        return "MAP_GAS";
    }

    @Override
    public RuleResult evaluate(MapGasInput in, Map<String, Object> params) {
        BigDecimal o2Max = RuleParams.number(params, "o2MaxPct");
        if (o2Max.signum() < 0) throw new IllegalArgumentException("profile param 'o2MaxPct' must be >= 0");
        boolean hasMin = params.containsKey("co2MinPct"), hasMax = params.containsKey("co2MaxPct");
        if (hasMin != hasMax) throw new IllegalArgumentException("profile params co2MinPct and co2MaxPct must be given together");
        BigDecimal co2Min = hasMin ? RuleParams.number(params, "co2MinPct") : null;
        BigDecimal co2Max = hasMax ? RuleParams.number(params, "co2MaxPct") : null;
        if (hasMin && co2Min.compareTo(co2Max) > 0) throw new IllegalArgumentException("co2MinPct must not exceed co2MaxPct");

        if (in.o2Pct() == null || in.o2Pct().signum() < 0 || in.o2Pct().compareTo(HUNDRED) > 0) {
            throw new IllegalArgumentException("o2Pct must be between 0 and 100");
        }
        if (in.co2Pct() != null && (in.co2Pct().signum() < 0 || in.co2Pct().compareTo(HUNDRED) > 0)) {
            throw new IllegalArgumentException("co2Pct must be between 0 and 100");
        }
        Map<String, BigDecimal> metrics = new LinkedHashMap<>();
        metrics.put("o2Pct", in.o2Pct());
        if (in.co2Pct() != null) metrics.put("co2Pct", in.co2Pct());
        List<Flag> flags = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        steps.add("O2 " + in.o2Pct() + "% vs max " + o2Max + "%");
        if (in.o2Pct().compareTo(o2Max) > 0) flags.add(new Flag("HIGH_RESIDUAL_OXYGEN", Severity.BLOCK));
        if (Boolean.FALSE.equals(in.sealTestPassed())) {
            flags.add(new Flag("SEAL_LEAK_SUSPECTED", Severity.BLOCK));
            steps.add("seal test failed");
        } else if (hasMin && in.co2Pct() != null
                && (in.co2Pct().compareTo(co2Min) < 0 || in.co2Pct().compareTo(co2Max) > 0)) {
            flags.add(new Flag("SEAL_LEAK_SUSPECTED", Severity.WARN));
            steps.add("CO2 " + in.co2Pct() + "% outside [" + co2Min + ", " + co2Max + "]");
        }
        return new RuleResult(metrics, flags, steps);
    }
}
