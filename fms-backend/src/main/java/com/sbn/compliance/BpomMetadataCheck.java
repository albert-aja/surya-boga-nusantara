package com.sbn.compliance;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/** Pure check of the BPOM batch metadata of a lot against its item's release rules. */
final class BpomMetadataCheck {

    private BpomMetadataCheck() { }

    /** Reasons the lot may not be released; empty when the item is not BPOM-required or the metadata is complete. */
    static List<String> reasons(ReleaseRules rules, String lotNo, Instant expiresAt, Instant manufacturedAt) {
        List<String> out = new ArrayList<>();
        if (rules == null || !rules.bpomRequired()) return out;
        if (rules.bpomRegNo() == null || rules.bpomRegNo().isBlank()) out.add("BPOM registration number missing");
        String pattern = rules.batchCodePattern();
        if (pattern != null && !pattern.isBlank()) {
            SafeRegex.Result r = lotNo == null ? SafeRegex.Result.NO_MATCH : SafeRegex.matches(pattern, lotNo);
            if (r == SafeRegex.Result.NO_MATCH) {
                out.add("batch code " + (lotNo == null ? "(none)" : lotNo) + " does not match the registered format");
            } else if (r != SafeRegex.Result.MATCH) {
                out.add("batch code format could not be checked (" + r + "); fix the batch code pattern");
            }
        }
        if (manufacturedAt == null) {
            out.add("production date missing");
        } else {
            LocalDate made = LocalDate.ofInstant(manufacturedAt, ZoneOffset.UTC);
            if ((rules.bpomValidFrom() != null && made.isBefore(rules.bpomValidFrom()))
                    || (rules.bpomValidUntil() != null && made.isAfter(rules.bpomValidUntil()))) {
                out.add("registration " + rules.bpomRegNo() + " was not valid on the production date " + made);
            }
        }
        if (expiresAt == null) out.add("expiry date missing");
        return out;
    }
}
