package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.Rule;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Frying oil degradation: total polar materials and free fatty acids against filter and discard limits. */
public class FryingOilRule implements Rule<FryingOilInput> {

    @Override
    public String code() {
        return "FRYING_OIL";
    }

    @Override
    public RuleResult evaluate(FryingOilInput in, Map<String, Object> params) {
        BigDecimal tpmFilter = nonNegative(params, "tpmFilterPct");
        BigDecimal tpmDiscard = nonNegative(params, "tpmDiscardPct");
        BigDecimal ffaFilter = nonNegative(params, "ffaFilterPct");
        BigDecimal ffaDiscard = nonNegative(params, "ffaDiscardPct");
        if (tpmFilter.compareTo(tpmDiscard) > 0) throw new IllegalArgumentException("tpmFilterPct must not exceed tpmDiscardPct");
        if (ffaFilter.compareTo(ffaDiscard) > 0) throw new IllegalArgumentException("ffaFilterPct must not exceed ffaDiscardPct");
        BigDecimal maxHours = params.containsKey("maxHours") ? nonNegative(params, "maxHours") : null;
        BigDecimal maxBatches = params.containsKey("maxBatches") ? nonNegative(params, "maxBatches") : null;

        if (in.tpmPct() == null || in.tpmPct().signum() < 0) throw new IllegalArgumentException("tpmPct must be >= 0");
        if (in.ffaPct() == null || in.ffaPct().signum() < 0) throw new IllegalArgumentException("ffaPct must be >= 0");
        if (in.operatingHours() == null || in.operatingHours().signum() < 0) throw new IllegalArgumentException("operatingHours must be >= 0");
        if (in.batchCount() < 0) throw new IllegalArgumentException("batchCount must be >= 0");

        List<Flag> flags = new ArrayList<>();
        List<String> steps = List.of("TPM " + in.tpmPct() + "% (filter " + tpmFilter + ", discard " + tpmDiscard + "), FFA " + in.ffaPct()
                + "% (filter " + ffaFilter + ", discard " + ffaDiscard + "), " + in.operatingHours() + " h, " + in.batchCount() + " batches");
        if (in.tpmPct().compareTo(tpmDiscard) >= 0 || in.ffaPct().compareTo(ffaDiscard) >= 0) {
            flags.add(new Flag("OIL_DISCARD_MANDATORY", Severity.BLOCK));
        } else if (in.tpmPct().compareTo(tpmFilter) >= 0 || in.ffaPct().compareTo(ffaFilter) >= 0
                || (maxHours != null && in.operatingHours().compareTo(maxHours) >= 0)
                || (maxBatches != null && BigDecimal.valueOf(in.batchCount()).compareTo(maxBatches) >= 0)) {
            flags.add(new Flag("OIL_FILTER_NEEDED", Severity.WARN));
        }
        return new RuleResult(Map.of("tpmPct", in.tpmPct(), "ffaPct", in.ffaPct()), flags, steps);
    }

    private static BigDecimal nonNegative(Map<String, Object> params, String key) {
        BigDecimal v = RuleParams.number(params, key);
        if (v.signum() < 0) throw new IllegalArgumentException("profile param '" + key + "' must be >= 0");
        return v;
    }
}
