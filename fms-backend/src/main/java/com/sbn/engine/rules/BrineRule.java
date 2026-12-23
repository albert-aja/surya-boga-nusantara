package com.sbn.engine.rules;

import com.sbn.engine.core.Flag;
import com.sbn.engine.core.Rule;
import com.sbn.engine.core.RuleParams;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Brine and curing: final salt % = salt / (water + product water + salt) x 100, plus a nitrite ppm cap. */
public class BrineRule implements Rule<BrineInput> {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Override
    public String code() {
        return "BRINE";
    }

    @Override
    public RuleResult evaluate(BrineInput in, Map<String, Object> params) {
        BigDecimal saltMin = RuleParams.number(params, "saltMinPct");
        if (saltMin.signum() < 0) throw new IllegalArgumentException("profile param 'saltMinPct' must be >= 0");
        if (in.saltMassKg() == null || in.saltMassKg().signum() < 0) throw new IllegalArgumentException("saltMassKg must be >= 0");
        if (in.waterMassKg() == null || in.waterMassKg().signum() < 0) throw new IllegalArgumentException("waterMassKg must be >= 0");
        BigDecimal productWater = in.productWaterMassKg() == null ? BigDecimal.ZERO : in.productWaterMassKg();
        if (productWater.signum() < 0) throw new IllegalArgumentException("productWaterMassKg must be >= 0");
        BigDecimal total = in.waterMassKg().add(productWater).add(in.saltMassKg());
        if (total.signum() <= 0) throw new IllegalArgumentException("the total brine mass must be > 0");
        if (in.nitritePpm() != null && in.nitritePpm().signum() < 0) throw new IllegalArgumentException("nitritePpm must be >= 0");

        BigDecimal saltPct = in.saltMassKg().multiply(HUNDRED).divide(total, 3, RoundingMode.HALF_UP);
        List<Flag> flags = new ArrayList<>();
        List<String> steps = new ArrayList<>();
        steps.add("final salt % = " + in.saltMassKg() + " / (" + in.waterMassKg() + " + " + productWater + " + " + in.saltMassKg() + ") x 100 = " + saltPct);
        // compare exactly, on the unrounded fraction
        if (in.saltMassKg().multiply(HUNDRED).compareTo(saltMin.multiply(total)) < 0) {
            flags.add(new Flag("UNDER_SALTED_SPOILAGE_RISK", Severity.BLOCK));
        }
        if (in.nitritePpm() != null) {
            BigDecimal nitriteMax = RuleParams.number(params, "nitriteMaxPpm");
            steps.add("nitrite " + in.nitritePpm() + " ppm vs max " + nitriteMax);
            if (in.nitritePpm().compareTo(nitriteMax) > 0) flags.add(new Flag("NITRITE_LIMIT_EXCEEDED", Severity.BLOCK));
        }
        return new RuleResult(Map.of("finalSaltPct", saltPct), flags, steps);
    }
}
