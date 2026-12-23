package com.sbn.engine.rules;

import com.sbn.engine.core.Flag;
import com.sbn.engine.core.RuleParams;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import com.sbn.engine.core.TimeSeriesRule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Two-stage cooling (e.g. 60 to 21 C within 2 h, then 21 to 5 C within 4 h), timed from the readings. */
public class RapidCoolingRule implements TimeSeriesRule<CoolingInput> {

    @Override
    public String code() {
        return "RAPID_COOLING";
    }

    @Override
    public RuleResult evaluate(CoolingInput in, Map<String, Object> params) {
        BigDecimal hot = RuleParams.number(params, "hotC");
        BigDecimal mid = RuleParams.number(params, "midC");
        BigDecimal cold = RuleParams.number(params, "coldC");
        if (hot.compareTo(mid) <= 0 || mid.compareTo(cold) <= 0) {
            throw new IllegalArgumentException("profile params must satisfy hotC > midC > coldC");
        }
        BigDecimal max1 = positive(params, "stage1MaxMinutes");
        BigDecimal max2 = positive(params, "stage2MaxMinutes");
        List<TempReading> readings = Readings.validated(in == null ? null : in.readings());
        Instant asOf = in.asOf();
        if (asOf == null) throw new IllegalArgumentException("asOf is required");
        if (asOf.isBefore(readings.get(readings.size() - 1).at())) throw new IllegalArgumentException("asOf must not be before the last reading");

        int startIdx = -1;
        for (int i = 0; i < readings.size(); i++) {
            if (readings.get(i).tempC().compareTo(hot) >= 0) { startIdx = i; break; }
        }
        if (startIdx < 0) throw new IllegalArgumentException("no reading at or above hotC; cooling has not started");
        // cooling begins with the last reading of the hot run, not the first (logging may start during cooking or hot-hold)
        while (startIdx + 1 < readings.size() && readings.get(startIdx + 1).tempC().compareTo(hot) >= 0) startIdx++;
        Instant start = readings.get(startIdx).at();
        Instant t1 = null, t2 = null;
        for (int i = startIdx + 1; i < readings.size(); i++) {
            TempReading r = readings.get(i);
            if (t1 == null && r.tempC().compareTo(mid) <= 0) t1 = r.at();
            if (t1 != null && t2 == null && r.tempC().compareTo(cold) <= 0) t2 = r.at();
        }
        BigDecimal stage1 = minutes(start, t1 != null ? t1 : asOf);
        Map<String, BigDecimal> metrics = new LinkedHashMap<>();
        metrics.put("stage1Minutes", stage1);
        List<String> steps = new ArrayList<>();
        steps.add("stage 1 (>= " + hot + " to <= " + mid + "): " + stage1 + " min of " + max1 + (t1 == null ? " (still open)" : ""));
        boolean breach = over(start, t1 != null ? t1 : asOf, max1);
        if (t1 != null) {
            BigDecimal stage2 = minutes(t1, t2 != null ? t2 : asOf);
            metrics.put("stage2Minutes", stage2);
            steps.add("stage 2 (to <= " + cold + "): " + stage2 + " min of " + max2 + (t2 == null ? " (still open)" : ""));
            if (over(t1, t2 != null ? t2 : asOf, max2)) breach = true;
        }
        List<Flag> flags = List.of(breach ? new Flag("DANGER_ZONE_BREACH_QUARANTINE", Severity.BLOCK) : new Flag("COOLING_ON_TRACK", Severity.INFO));
        return new RuleResult(metrics, flags, steps);
    }

    /** Compares the exact duration; the minutes in the metrics are rounded for reading only. */
    private static boolean over(Instant from, Instant to, BigDecimal maxMinutes) {
        return BigDecimal.valueOf(Duration.between(from, to).toNanos()).compareTo(maxMinutes.multiply(BigDecimal.valueOf(60_000_000_000L))) > 0;
    }

    private static BigDecimal minutes(Instant from, Instant to) {
        return BigDecimal.valueOf(Duration.between(from, to).toMillis()).divide(BigDecimal.valueOf(60000), 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal positive(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() <= 0) throw new IllegalArgumentException("profile param '" + key + "' must be > 0");
        return v;
    }
}
