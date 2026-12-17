package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.Rule;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Water activity and moisture risk bands for dry goods at intake. */
public class WaterActivityRule implements Rule<WaterActivityInput> {

    @Override
    public String code() {
        return "WATER_ACTIVITY";
    }

    @Override
    public RuleResult evaluate(WaterActivityInput in, Map<String, Object> params) {
        BigDecimal stableBelow = RuleParams.number(params, "shelfStableBelow");
        BigDecimal moldMax = RuleParams.number(params, "moldRiskMax");
        if (stableBelow.compareTo(moldMax) > 0) {
            throw new IllegalArgumentException("shelfStableBelow must not exceed moldRiskMax");
        }
        if (in.aw() == null || in.aw().signum() < 0 || in.aw().compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("aw must be between 0 and 1");
        }
        List<Flag> flags = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        if (in.aw().compareTo(stableBelow) < 0) {
            flags.add(new Flag("SAFE_DRY_STORAGE", Severity.INFO));
            steps.add("aw " + in.aw() + " < " + stableBelow + ": shelf stable");
        } else if (in.aw().compareTo(moldMax) <= 0) {
            flags.add(new Flag("MOLD_RISK_HIGH", Severity.WARN));
            steps.add("aw " + in.aw() + " in [" + stableBelow + ", " + moldMax + "]: mold/yeast risk");
        } else {
            flags.add(new Flag("REQUIRES_REDRYING", Severity.BLOCK));
            steps.add("aw " + in.aw() + " > " + moldMax + ": bacterial growth risk");
        }
        if (in.moisturePct() != null && params.containsKey("moistureMaxPct")) {
            BigDecimal max = RuleParams.number(params, "moistureMaxPct");
            if (in.moisturePct().compareTo(max) > 0) {
                if (flags.stream().noneMatch(f -> f.code().equals("REQUIRES_REDRYING"))) {
                    flags.add(new Flag("REQUIRES_REDRYING", Severity.BLOCK));
                }
                steps.add("moisture " + in.moisturePct() + "% > " + max + "%");
            }
        }
        return new RuleResult(Map.of("aw", in.aw()), flags, steps);
    }
}
