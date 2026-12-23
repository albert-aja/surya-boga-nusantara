package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import com.pms.engine.core.TimeSeriesRule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fermentation kinetics: one stage flag from the sugar-drop rate and pH, plus harvest window, drift, acidity and anomaly flags. */
public class FermentationRule implements TimeSeriesRule<FermentInput> {

    private static final BigDecimal NANOS_PER_HOUR = BigDecimal.valueOf(3_600_000_000_000L);

    @Override
    public String code() {
        return "FERMENTATION";
    }

    @Override
    public RuleResult evaluate(FermentInput in, Map<String, Object> params) {
        BigDecimal targetTemp = RuleParams.number(params, "targetTempC");
        BigDecimal tol = nonNegative(params, "tempToleranceC");
        BigDecimal lag = nonNegative(params, "lagHours");
        BigDecimal activeRate = positive(params, "activeBrixDropPerHour");
        BigDecimal targetPh = RuleParams.number(params, "targetPh");
        BigDecimal overAcid = RuleParams.number(params, "overAcidPh");
        if (overAcid.compareTo(targetPh) >= 0) throw new IllegalArgumentException("profile param 'overAcidPh' must be below targetPh");
        BigDecimal harvestStart = nonNegative(params, "harvestStartHours");
        BigDecimal harvestEnd = nonNegative(params, "harvestEndHours");
        if (harvestStart.compareTo(harvestEnd) > 0) throw new IllegalArgumentException("harvestStartHours must not exceed harvestEndHours");
        BigDecimal anomalyBrix = nonNegative(params, "anomalyBrixRise");
        BigDecimal anomalyPh = nonNegative(params, "anomalyPhRise");

        List<FermentReading> readings = in == null ? null : in.readings();
        if (readings == null || readings.isEmpty()) throw new IllegalArgumentException("at least one reading is required");
        for (int i = 0; i < readings.size(); i++) {
            FermentReading r = readings.get(i);
            if (r == null || r.at() == null || r.brix() == null || r.ph() == null || r.tempC() == null) {
                throw new IllegalArgumentException("every reading needs a time, brix, pH and temperature");
            }
            if (i > 0 && !r.at().isAfter(readings.get(i - 1).at())) throw new IllegalArgumentException("readings must be in strictly increasing time order");
        }
        Instant asOf = in.asOf();
        FermentReading first = readings.get(0), last = readings.get(readings.size() - 1);
        if (asOf == null) throw new IllegalArgumentException("asOf is required");
        if (asOf.isBefore(last.at())) throw new IllegalArgumentException("asOf must not be before the last reading");

        BigDecimal elapsed = hours(first.at(), asOf, 10);
        Map<String, BigDecimal> metrics = new LinkedHashMap<>();
        metrics.put("elapsedHours", elapsed.setScale(2, RoundingMode.HALF_UP));
        metrics.put("lastPh", last.ph());
        metrics.put("lastBrix", last.brix());
        metrics.put("lastTempC", last.tempC());
        List<String> steps = new ArrayList<>();
        BigDecimal rate = null;
        boolean active = false;
        if (readings.size() >= 2) {
            FermentReading prev = readings.get(readings.size() - 2);
            rate = prev.brix().subtract(last.brix()).divide(hours(prev.at(), last.at(), 10), 3, RoundingMode.HALF_UP);
            metrics.put("brixDropRatePerHour", rate);
            // exact comparison: drop >= activeRate * interval, without rounding the rate first
            active = prev.brix().subtract(last.brix()).multiply(NANOS_PER_HOUR)
                    .compareTo(activeRate.multiply(BigDecimal.valueOf(Duration.between(prev.at(), last.at()).toNanos()))) >= 0;
            steps.add("last interval brix drop " + rate + " per hour (active from " + activeRate + ")");
        }

        List<Flag> flags = new ArrayList<>();
        boolean phReached = last.ph().compareTo(targetPh) <= 0;
        if (active) {
            flags.add(new Flag("STAGE_ACTIVE", Severity.INFO));
        } else if (phReached) {
            flags.add(new Flag("STAGE_CONDITIONING", Severity.INFO));
        } else if (elapsed.compareTo(lag) <= 0) {
            flags.add(new Flag("STAGE_LAG", Severity.INFO));
        } else {
            flags.add(new Flag("STUCK_FERMENTATION", Severity.BLOCK));
        }
        if (phReached && elapsed.compareTo(harvestStart) >= 0 && elapsed.compareTo(harvestEnd) <= 0) {
            flags.add(new Flag("HARVEST_WINDOW_OPEN", Severity.INFO));
        }
        if (elapsed.compareTo(harvestEnd) > 0) flags.add(new Flag("HARVEST_WINDOW_MISSED", Severity.WARN));
        if (last.tempC().compareTo(targetTemp.add(tol)) > 0) flags.add(new Flag("TEMP_DRIFT_WARM", Severity.WARN));
        if (last.tempC().compareTo(targetTemp.subtract(tol)) < 0) flags.add(new Flag("TEMP_DRIFT_COOL", Severity.WARN));
        if (last.ph().compareTo(overAcid) < 0) flags.add(new Flag("OVER_ACIDIFICATION_RISK", Severity.WARN));
        for (int i = 1; i < readings.size(); i++) {
            FermentReading a = readings.get(i - 1), b = readings.get(i);
            if (b.brix().subtract(a.brix()).compareTo(anomalyBrix) > 0 || b.ph().subtract(a.ph()).compareTo(anomalyPh) > 0) {
                flags.add(new Flag("CONTAMINATION_OR_ANOMALY", Severity.BLOCK));
                steps.add("brix or pH rose between " + a.at() + " and " + b.at());
                break;
            }
        }
        steps.add("elapsed " + elapsed.setScale(2, RoundingMode.HALF_UP) + " h; pH " + last.ph() + " (target " + targetPh + "); temperature " + last.tempC());
        return new RuleResult(metrics, flags, steps);
    }

    private static BigDecimal hours(Instant from, Instant to, int scale) {
        return BigDecimal.valueOf(Duration.between(from, to).toNanos()).divide(NANOS_PER_HOUR, scale, RoundingMode.HALF_UP);
    }

    private static BigDecimal positive(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() <= 0) throw new IllegalArgumentException("profile param '" + key + "' must be > 0");
        return v;
    }

    private static BigDecimal nonNegative(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() < 0) throw new IllegalArgumentException("profile param '" + key + "' must be >= 0");
        return v;
    }
}
