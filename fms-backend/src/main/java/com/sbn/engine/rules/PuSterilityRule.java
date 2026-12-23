package com.sbn.engine.rules;

import com.sbn.engine.core.Flag;
import com.sbn.engine.core.RuleParams;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import com.sbn.engine.core.TimeSeriesRule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Pasteurization units (PU) or F0: sum over the heat step of minutes x 10^((T - Tref)/z), trapezoid over the readings. */
public class PuSterilityRule implements TimeSeriesRule<ThermalInput> {

    @Override
    public String code() {
        return "PU_STERILITY";
    }

    @Override
    public RuleResult evaluate(ThermalInput in, Map<String, Object> params) {
        BigDecimal ref = RuleParams.number(params, "refTempC");
        BigDecimal z = positive(params, "zC");
        BigDecimal target = positive(params, "targetPu");
        BigDecimal maxPu = null;
        if (params.containsKey("maxPu")) {
            maxPu = RuleParams.number(params, "maxPu");
            if (maxPu.compareTo(target) < 0) throw new IllegalArgumentException("profile param 'maxPu' must not be below targetPu");
        }
        List<TempReading> readings = Readings.validated(in == null ? null : in.readings());

        double zD = z.doubleValue(), refD = ref.doubleValue();
        double pu = 0;
        List<String> steps = new ArrayList<>();
        for (int i = 0; i + 1 < readings.size(); i++) {
            TempReading a = readings.get(i), b = readings.get(i + 1);
            double la = Math.pow(10, (a.tempC().doubleValue() - refD) / zD);
            double lb = Math.pow(10, (b.tempC().doubleValue() - refD) / zD);
            double minutes = Duration.between(a.at(), b.at()).toMillis() / 60000.0;
            pu += (la + lb) / 2.0 * minutes;
            steps.add("interval " + a.at() + " -> " + b.at() + ": " + minutes + " min x mean lethal rate " + (la + lb) / 2.0);
        }
        BigDecimal puExact = BigDecimal.valueOf(pu);
        BigDecimal puValue = puExact.setScale(2, RoundingMode.HALF_UP);
        List<Flag> flags = new ArrayList<>();
        if (puExact.compareTo(target) >= 0) {
            flags.add(new Flag("KILL_STEP_VERIFIED", Severity.INFO));
            if (maxPu != null && puExact.compareTo(maxPu) > 0) flags.add(new Flag("OVER_PROCESSED_QUALITY_LOSS", Severity.WARN));
        } else {
            flags.add(new Flag("UNDER_PROCESSED_HOLD", Severity.BLOCK));
        }
        steps.add("PU = " + puValue + " vs target " + target);
        return new RuleResult(Map.of("pu", puValue), flags, steps);
    }

    private static BigDecimal positive(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() <= 0) throw new IllegalArgumentException("profile param '" + key + "' must be > 0");
        return v;
    }
}
