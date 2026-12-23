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

/** Seasoning, oil or slurry applied per kg of base product in a coating drum, against a band and a clumping limit. */
public class SeasoningRatioRule implements Rule<SeasoningInput> {

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    @Override
    public String code() {
        return "SEASONING_RATIO";
    }

    @Override
    public RuleResult evaluate(SeasoningInput in, Map<String, Object> params) {
        BigDecimal min = RuleParams.number(params, "minGPerKg");
        BigDecimal max = RuleParams.number(params, "maxGPerKg");
        BigDecimal clumping = RuleParams.number(params, "clumpingGPerKg");
        if (min.compareTo(max) > 0) throw new IllegalArgumentException("minGPerKg must not exceed maxGPerKg");
        if (max.compareTo(clumping) > 0) throw new IllegalArgumentException("maxGPerKg must not exceed clumpingGPerKg");
        if (in.baseKg() == null || in.baseKg().signum() <= 0) throw new IllegalArgumentException("baseKg must be > 0");
        if (in.seasoningKg() == null || in.seasoningKg().signum() < 0) throw new IllegalArgumentException("seasoningKg must be >= 0");

        BigDecimal ratio = in.seasoningKg().multiply(THOUSAND).divide(in.baseKg(), 2, RoundingMode.HALF_UP);
        BigDecimal grams = in.seasoningKg().multiply(THOUSAND);
        List<Flag> flags = new ArrayList<>();
        if (grams.compareTo(min.multiply(in.baseKg())) < 0) flags.add(new Flag("SEASONING_UNDER_APPLIED", Severity.WARN));
        if (grams.compareTo(max.multiply(in.baseKg())) > 0) flags.add(new Flag("SEASONING_OVER_APPLIED", Severity.WARN));
        if (grams.compareTo(clumping.multiply(in.baseKg())) > 0) flags.add(new Flag("CLUMPING_RISK", Severity.WARN));
        return new RuleResult(Map.of("gPerKg", ratio), flags, List.of(
                ratio + " g/kg = " + in.seasoningKg() + " kg x 1000 / " + in.baseKg() + " kg; band " + min + "-" + max + ", clumping above " + clumping));
    }
}
