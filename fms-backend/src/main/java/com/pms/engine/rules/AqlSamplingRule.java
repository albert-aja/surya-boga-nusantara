package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.Rule;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/** Incoming acceptance sampling: defect % of a sample against profile limits. */
public class AqlSamplingRule implements Rule<AqlInput> {

    @Override
    public String code() {
        return "AQL_SAMPLING";
    }

    @Override
    public RuleResult evaluate(AqlInput in, Map<String, Object> params) {
        if (in.sampleSize() <= 0) throw new IllegalArgumentException("sampleSize must be > 0");
        if (in.defectiveUnits() < 0 || in.defectiveUnits() > in.sampleSize()) {
            throw new IllegalArgumentException("defectiveUnits must be between 0 and sampleSize");
        }
        BigDecimal accept = RuleParams.number(params, "acceptMaxDefectPct");
        BigDecimal conditional = RuleParams.number(params, "conditionalMaxDefectPct");
        if (accept.compareTo(conditional) > 0) {
            throw new IllegalArgumentException("acceptMaxDefectPct must not exceed conditionalMaxDefectPct");
        }

        BigDecimal defectPct = BigDecimal.valueOf(in.defectiveUnits()).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(in.sampleSize()), 2, RoundingMode.HALF_UP);

        Flag flag;
        if (defectPct.compareTo(accept) <= 0) {
            flag = new Flag("LOT_ACCEPTED", Severity.INFO);
        } else if (defectPct.compareTo(conditional) <= 0) {
            flag = new Flag("CONDITIONAL_USE_REWORK", Severity.WARN);
        } else {
            flag = new Flag("LOT_REJECTED_RETURN", Severity.BLOCK);
        }
        return new RuleResult(Map.of("defectPct", defectPct), List.of(flag), List.of(
                "defect% = defective / sample * 100 = " + in.defectiveUnits() + " / " + in.sampleSize()
                        + " * 100 = " + defectPct,
                "accept <= " + accept + ", conditional <= " + conditional));
    }
}
