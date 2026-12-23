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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Drying/baking moisture-loss curve: loss vs target, over-drying, and drying rate (case-hardening risk). */
public class MoistureCurveRule implements TimeSeriesRule<MoistureInput> {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal NANOS_PER_HOUR = new BigDecimal("3600000000000");

    @Override
    public String code() {
        return "MOISTURE_CURVE";
    }

    @Override
    public RuleResult evaluate(MoistureInput in, Map<String, Object> params) {
        BigDecimal target = positive(params, "targetLossPct");
        BigDecimal margin = RuleParams.number(params, "overDryMarginPct");
        if (margin.signum() < 0) throw new IllegalArgumentException("profile param 'overDryMarginPct' must be >= 0");
        BigDecimal maxRate = positive(params, "maxRatePctPerHour");

        List<WeightPoint> pts = in.points();
        if (pts == null || pts.isEmpty()) throw new IllegalArgumentException("at least one weight reading is required");
        for (WeightPoint p : pts) {
            if (p == null || p.at() == null || p.weightKg() == null || p.weightKg().signum() <= 0) {
                throw new IllegalArgumentException("every reading needs a time and a weight > 0");
            }
        }
        BigDecimal w0 = pts.get(0).weightKg();
        for (int i = 1; i < pts.size(); i++) {
            if (!pts.get(i).at().isAfter(pts.get(i - 1).at())) {
                throw new IllegalArgumentException("readings must be in strictly increasing time order");
            }
            if (pts.get(i).weightKg().compareTo(w0) > 0) {
                throw new IllegalArgumentException("weight must not rise above the first reading");
            }
        }
        WeightPoint last = pts.get(pts.size() - 1);
        BigDecimal loss = w0.subtract(last.weightKg()).multiply(HUNDRED).divide(w0, 2, RoundingMode.HALF_UP);

        Map<String, BigDecimal> metrics = new LinkedHashMap<>();
        List<String> steps = new ArrayList<>();
        List<Flag> flags = new ArrayList<>();
        metrics.put("lossPct", loss);
        steps.add("loss% = (W0 - Wcurrent) / W0 * 100 = (" + w0 + " - " + last.weightKg() + ") / " + w0 + " * 100 = " + loss);

        BigDecimal rate = null;
        if (pts.size() >= 2) {
            WeightPoint prev = pts.get(pts.size() - 2);
            BigDecimal hours = new BigDecimal(Duration.between(prev.at(), last.at()).toNanos())
                    .divide(NANOS_PER_HOUR, 20, RoundingMode.HALF_UP);
            if (hours.signum() > 0) {
                rate = prev.weightKg().subtract(last.weightKg()).multiply(HUNDRED)
                        .divide(w0, 10, RoundingMode.HALF_UP).divide(hours, 2, RoundingMode.HALF_UP);
                metrics.put("ratePctPerHour", rate);
                steps.add("last interval rate = " + rate + " %/h (max " + maxRate + ")");
                if (rate.compareTo(maxRate) > 0) flags.add(new Flag("CASE_HARDENING_RISK", Severity.WARN));
            }
        }
        BigDecimal overAt = target.add(margin);
        if (loss.compareTo(overAt) > 0) {
            flags.add(new Flag("OVER_DRYING_YIELD_LOSS", Severity.WARN));
        } else if (loss.compareTo(target) >= 0) {
            flags.add(new Flag("TARGET_DRYNESS_HIT", Severity.INFO));
        } else if (rate != null && rate.signum() > 0) {
            BigDecimal minutes = target.subtract(loss).divide(rate, 10, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP);
            metrics.put("projectedMinutesToTarget", minutes);
            steps.add("projected " + minutes + " min to reach " + target + "% loss at the last rate");
        }
        return new RuleResult(metrics, flags, steps);
    }

    private static BigDecimal positive(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() <= 0) throw new IllegalArgumentException("profile param '" + key + "' must be > 0");
        return v;
    }
}
