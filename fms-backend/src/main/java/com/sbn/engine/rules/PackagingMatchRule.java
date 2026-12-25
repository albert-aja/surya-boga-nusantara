package com.sbn.engine.rules;

import com.sbn.engine.core.Flag;
import com.sbn.engine.core.Rule;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Is the printed packaging on the line the art the packing order pinned? Has no parameters. */
public class PackagingMatchRule implements Rule<PackagingMatchInput> {

    /** Declared in the order the reasons are reported. */
    private enum Reason {
        NO_SPEC_PINNED, NO_ART_RECORDED, LOT_NOT_ISSUED_TO_WO, FLAVOR_MISMATCH, PACK_SIZE_MISMATCH, MARKET_MISMATCH, PLANT_MISMATCH,
        SPEC_VERSION_OLD
    }

    @Override
    public String code() {
        return "PACKAGING_MATCH";
    }

    @Override
    public RuleResult evaluate(PackagingMatchInput in, Map<String, Object> params) {
        if (in.expected() == null || in.loaded() == null || in.loaded().isEmpty()) {
            throw new IllegalArgumentException("scan at least one packaging lot");
        }
        EnumSet<Reason> reasons = EnumSet.noneOf(Reason.class);
        List<String> steps = new ArrayList<>();
        if (in.expected().isEmpty()) reasons.add(Reason.NO_SPEC_PINNED);
        for (var roll : in.loaded()) {
            EnumSet<Reason> found = EnumSet.noneOf(Reason.class);
            if (roll.art() == null) found.add(Reason.NO_ART_RECORDED);
            else if (!in.expected().isEmpty() && !in.expected().contains(roll.art())) found.addAll(differences(in.expected(), roll.art()));
            if (!roll.issued()) found.add(Reason.LOT_NOT_ISSUED_TO_WO);
            steps.add("lot " + roll.lotNo() + ": " + (found.isEmpty() ? "matches" : found));
            reasons.addAll(found);
        }
        List<Flag> flags = new ArrayList<>();
        if (reasons.isEmpty()) {
            flags.add(new Flag("PACKAGING_MATCH_VERIFIED", Severity.INFO));
        } else {
            flags.add(new Flag("PACKAGING_MISMATCH_BLOCK", Severity.BLOCK));
            reasons.forEach(r -> flags.add(new Flag(r.name(), Severity.BLOCK)));
        }
        return new RuleResult(Map.of("lotsChecked", BigDecimal.valueOf(in.loaded().size())), flags, steps);
    }

    /** Against the pinned art of the same spec when there is one, so a re-issued version reads as old and not as wrong. */
    private static EnumSet<Reason> differences(List<PackagingMatchInput.PackArt> expected, PackagingMatchInput.PackArt got) {
        var want = expected.stream().filter(e -> e.specId().equals(got.specId())).findFirst().orElse(expected.get(0));
        EnumSet<Reason> out = EnumSet.noneOf(Reason.class);
        if (!Objects.equals(want.brand(), got.brand()) || !Objects.equals(want.flavorCode(), got.flavorCode())) out.add(Reason.FLAVOR_MISMATCH);
        if (!Objects.equals(want.itemId(), got.itemId())) out.add(Reason.PACK_SIZE_MISMATCH);
        if (!Objects.equals(want.market(), got.market())) out.add(Reason.MARKET_MISMATCH);
        if (!Objects.equals(want.plantCode(), got.plantCode())) out.add(Reason.PLANT_MISMATCH);
        if (want.specId().equals(got.specId()) && !want.specVersionId().equals(got.specVersionId())) out.add(Reason.SPEC_VERSION_OLD);
        return out;
    }
}
