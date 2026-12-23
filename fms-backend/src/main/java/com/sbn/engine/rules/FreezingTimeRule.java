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

/**
 * Freezing time by Plank's approximation for a slab: t = rho x L / (Tf - Ta) x (P a / h + R a^2 / k).
 * Flags a run that took much longer than estimated (ice crystal risk) or did not reach the core target.
 */
public class FreezingTimeRule implements Rule<FreezingInput> {

    @Override
    public String code() {
        return "FREEZING_TIME";
    }

    @Override
    public RuleResult evaluate(FreezingInput in, Map<String, Object> params) {
        BigDecimal freezingPoint = RuleParams.number(params, "freezingPointC");
        BigDecimal targetCore = RuleParams.number(params, "targetCoreC");
        double rho = positive(params, "densityKgM3");
        double latent = positive(params, "latentHeatJPerKg");
        double k = positive(params, "conductivityWPerMK");
        double h = positive(params, "filmCoeffWPerM2K");
        double p = positive(params, "shapeP");
        double r = positive(params, "shapeR");
        BigDecimal slow = RuleParams.number(params, "slowFactor");
        if (slow.compareTo(BigDecimal.ONE) < 0) throw new IllegalArgumentException("profile param 'slowFactor' must be >= 1");

        if (in.thicknessM() == null || in.thicknessM().signum() <= 0) throw new IllegalArgumentException("thicknessM must be > 0");
        if (in.airTempC() == null || in.airTempC().compareTo(freezingPoint) >= 0) {
            throw new IllegalArgumentException("airTempC must be below the freezing point " + freezingPoint);
        }
        if (in.actualHours() == null || in.actualHours().signum() < 0) throw new IllegalArgumentException("actualHours must be >= 0");
        if (in.finalCoreTempC() == null) throw new IllegalArgumentException("finalCoreTempC is required");

        double a = in.thicknessM().doubleValue();
        double deltaT = freezingPoint.doubleValue() - in.airTempC().doubleValue();
        double seconds = rho * latent / deltaT * (p * a / h + r * a * a / k);
        BigDecimal estimatedExact = BigDecimal.valueOf(seconds / 3600.0);
        BigDecimal estimated = estimatedExact.setScale(3, RoundingMode.HALF_UP);

        List<Flag> flags = new ArrayList<>();
        if (in.actualHours().compareTo(estimatedExact.multiply(slow)) > 0) flags.add(new Flag("SLOW_FREEZE_ICE_CRYSTAL_RISK", Severity.WARN));
        if (in.finalCoreTempC().compareTo(targetCore) > 0) flags.add(new Flag("CORE_TEMP_NOT_REACHED", Severity.BLOCK));
        return new RuleResult(Map.of("estimatedHours", estimated), flags, List.of(
                "Plank: t = rho L / (Tf - Ta) x (P a/h + R a^2/k) = " + estimated + " h for a = " + a + " m",
                "actual " + in.actualHours() + " h vs allowed " + estimated.multiply(slow).setScale(3, RoundingMode.HALF_UP) + " h; core "
                        + in.finalCoreTempC() + " C vs target " + targetCore + " C"));
    }

    private static double positive(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() <= 0) throw new IllegalArgumentException("profile param '" + key + "' must be > 0");
        return v.doubleValue();
    }
}
