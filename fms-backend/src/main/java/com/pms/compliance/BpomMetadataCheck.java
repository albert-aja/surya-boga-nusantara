package com.pms.compliance;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Pure check of the BPOM batch metadata of a lot against its item's release rules. */
final class BpomMetadataCheck {

    private BpomMetadataCheck() { }

    /** Reasons the lot may not be released; empty when the item is not BPOM-required or the metadata is complete. */
    static List<String> reasons(ReleaseRules rules, String lotNo, Instant expiresAt) {
        List<String> out = new ArrayList<>();
        if (rules == null || !rules.bpomRequired()) return out;
        if (rules.bpomRegNo() == null || rules.bpomRegNo().isBlank()) out.add("BPOM registration number missing");
        String pattern = rules.batchCodePattern();
        if (pattern != null && !pattern.isBlank() && (lotNo == null || !lotNo.matches(pattern))) {
            out.add("batch code " + (lotNo == null ? "(none)" : lotNo) + " does not match the registered format");
        }
        if (expiresAt == null) out.add("expiry date missing");
        return out;
    }
}
