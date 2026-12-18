package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.Rule;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/** Pearson square: how much of a high and a low concentration stream makes a batch of the target concentration. */
public class PearsonStandardizationRule implements Rule<PearsonInput> {

    @Override
    public String code() {
        return "PEARSON_STANDARDIZATION";
    }

    @Override
    public RuleResult evaluate(PearsonInput in, Map<String, Object> params) {
        if (in.lowPct() == null || in.highPct() == null || in.targetPct() == null || in.batchMassKg() == null) {
            throw new IllegalArgumentException("lowPct, highPct, targetPct and batchMassKg are required");
        }
        if (in.lowPct().signum() < 0) throw new IllegalArgumentException("lowPct must be >= 0");
        if (in.lowPct().compareTo(in.highPct()) >= 0) throw new IllegalArgumentException("lowPct must be below highPct");
        if (in.batchMassKg().signum() <= 0) throw new IllegalArgumentException("batchMassKg must be > 0");

        if (in.targetPct().compareTo(in.lowPct()) < 0 || in.targetPct().compareTo(in.highPct()) > 0) {
            return new RuleResult(Map.of(), List.of(new Flag("OUT_OF_CORRECTION_RANGE", Severity.BLOCK)),
                    List.of("target " + in.targetPct() + "% is outside the streams [" + in.lowPct() + "%, " + in.highPct() + "%]"));
        }
        BigDecimal span = in.highPct().subtract(in.lowPct());
        BigDecimal highKg = in.batchMassKg().multiply(in.targetPct().subtract(in.lowPct())).divide(span, 3, RoundingMode.HALF_UP);
        BigDecimal lowKg = in.batchMassKg().subtract(highKg).setScale(3, RoundingMode.HALF_UP);
        return new RuleResult(Map.of("highKg", highKg, "lowKg", lowKg), List.of(new Flag("DOSING_ADJUSTED", Severity.INFO)), List.of(
                "high stream parts = target - low = " + in.targetPct().subtract(in.lowPct()) + ", low stream parts = high - target = "
                        + in.highPct().subtract(in.targetPct()) + " of " + span,
                "high " + highKg + " kg + low " + lowKg + " kg = " + in.batchMassKg() + " kg"));
    }
}
