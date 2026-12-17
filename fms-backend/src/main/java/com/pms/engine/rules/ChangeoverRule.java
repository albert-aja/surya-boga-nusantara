package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.Rule;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Checks the move from the previous batch's tags to the next batch's tags on a shared line. */
public class ChangeoverRule implements Rule<ChangeoverInput> {

    @Override
    public String code() {
        return "CHANGEOVER";
    }

    @Override
    public RuleResult evaluate(ChangeoverInput in, Map<String, Object> params) {
        if (in.previousTags() == null || in.nextTags() == null) {
            throw new IllegalArgumentException("previousTags and nextTags are required");
        }
        List<?> incompatible = RuleParams.requiredList(params, "incompatible");
        List<?> wetCleanTags = RuleParams.list(params, "wetCleanRequiredTags");

        for (Object pairObj : incompatible) {
            if (!(pairObj instanceof List<?> pair) || pair.size() != 2) {
                throw new IllegalArgumentException("incompatible must be a list of [prevTag, nextTag] pairs");
            }
            if (in.previousTags().contains(pair.get(0)) && in.nextTags().contains(pair.get(1))) {
                return result(new Flag("ALLERGEN_CHANGEOVER_BLOCK", Severity.BLOCK),
                        "incompatible pair " + pair + " found: block");
            }
        }
        Set<String> prev = in.previousTags();
        boolean needsWetClean = prev.stream().anyMatch(wetCleanTags::contains);
        if (needsWetClean && !in.wetCleanDone()) {
            return result(new Flag("WET_CLEAN_REQUIRED", Severity.WARN), "previous tags need wet clean; not done");
        }
        return result(new Flag("SEQUENCE_OPTIMAL", Severity.INFO),
                needsWetClean ? "wet clean done" : "no clean needed");
    }

    private static RuleResult result(Flag flag, String step) {
        return new RuleResult(Map.of(), List.of(flag), List.of(step));
    }
}
