package com.sbn.compliance;

import java.time.LocalDate;
import java.util.UUID;

/** Release rules of one item: BPOM metadata needed before release, and whether QA must release output lots. */
record ReleaseRules(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String bpomRegNo, String batchCodePattern,
                    LocalDate bpomValidFrom, LocalDate bpomValidUntil) {
    ReleaseRules(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String bpomRegNo, String batchCodePattern) {
        this(itemId, bpomRequired, qaReleaseRequired, bpomRegNo, batchCodePattern, null, null);
    }
}
