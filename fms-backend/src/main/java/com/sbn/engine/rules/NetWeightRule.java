package com.sbn.engine.rules;

import com.sbn.engine.core.Flag;
import com.sbn.engine.core.Rule;
import com.sbn.engine.core.RuleParams;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Net weight compliance: the mean must reach the label weight, no unit may fall below label - 2 x MAV (T2),
 * and only a limited share may fall below label - MAV (T1). Also reports overfill ("giveaway").
 */
public class NetWeightRule implements Rule<NetWeightInput> {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    @Override
    public String code() {
        return "NET_WEIGHT";
    }

    @Override
    public RuleResult evaluate(NetWeightInput in, Map<String, Object> params) {
        BigDecimal label = positive(params, "labelWeightG");
        BigDecimal mav = positive(params, "mavG");
        BigDecimal warn = nonNegative(params, "giveawayWarnG");
        BigDecimal maxT1 = nonNegative(params, "maxT1SharePct");
        List<BigDecimal> samples = in.sampleWeightsG();
        if (samples == null || samples.isEmpty()) throw new IllegalArgumentException("at least one sample weight is required");
        if (in.unitsInLot() != null && in.unitsInLot().signum() < 0) throw new IllegalArgumentException("unitsInLot must be >= 0");

        BigDecimal t1 = label.subtract(mav);
        BigDecimal t2 = label.subtract(mav.multiply(BigDecimal.valueOf(2)));
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal min = null;
        int belowT1 = 0;
        boolean belowT2 = false;
        for (BigDecimal s : samples) {
            if (s == null || s.signum() <= 0) throw new IllegalArgumentException("every sample weight must be > 0");
            sum = sum.add(s);
            if (min == null || s.compareTo(min) < 0) min = s;
            if (s.compareTo(t1) < 0) belowT1++;
            if (s.compareTo(t2) < 0) belowT2 = true;
        }
        int n = samples.size();
        BigDecimal mean = sum.divide(BigDecimal.valueOf(n), 3, RoundingMode.HALF_UP);
        BigDecimal giveaway = mean.subtract(label).max(BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP);
        BigDecimal t1Share = BigDecimal.valueOf(belowT1).multiply(HUNDRED).divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);

        Map<String, BigDecimal> metrics = new LinkedHashMap<>();
        metrics.put("sampleCount", BigDecimal.valueOf(n));
        metrics.put("meanG", mean);
        metrics.put("minG", min.setScale(3, RoundingMode.HALF_UP));
        metrics.put("giveawayPerUnitG", giveaway);
        metrics.put("t1SharePct", t1Share);
        if (in.unitsInLot() != null) {
            metrics.put("giveawayKg", giveaway.multiply(in.unitsInLot()).divide(THOUSAND, 3, RoundingMode.HALF_UP));
        }
        List<String> steps = new ArrayList<>();
        steps.add("mean = " + mean + " g vs label " + label + " g; T1 = " + t1 + " g, T2 = " + t2 + " g");
        steps.add("samples below T1: " + belowT1 + " of " + n + " (" + t1Share + "%, max " + maxT1 + "%)");

        List<Flag> flags = new ArrayList<>();
        // decide on exact values; the rounded mean and share above are for display only
        boolean meanBelowLabel = sum.compareTo(label.multiply(BigDecimal.valueOf(n))) < 0;
        boolean t1ShareTooHigh = BigDecimal.valueOf(belowT1).multiply(HUNDRED).compareTo(maxT1.multiply(BigDecimal.valueOf(n))) > 0;
        if (meanBelowLabel || belowT2 || t1ShareTooHigh) {
            flags.add(new Flag("UNDERWEIGHT_LEGAL_STOP", Severity.BLOCK));
        }
        if (giveaway.compareTo(warn) > 0) {
            flags.add(new Flag("HIGH_GIVEAWAY_RECALIBRATE_FILLER", Severity.WARN));
        }
        return new RuleResult(metrics, flags, steps);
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
