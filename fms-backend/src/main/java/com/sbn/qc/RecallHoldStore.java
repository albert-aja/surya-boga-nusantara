package com.sbn.qc;

import java.util.Optional;
import java.util.UUID;

/** Port: is this lot held by an active recall? */
interface RecallHoldStore {

    /** {@code viaSubject}: the lot is a named subject of the recall (held until the recall closes); otherwise a QUARANTINED finding holds it. */
    record Hold(String recallNo, boolean viaSubject) { }

    /**
     * The hold of an OPEN or ACTION_IN_PROGRESS recall: the lot is a LOT subject of it, or has a QUARANTINED finding in it.
     * FOUND findings do not hold a lot (they are suspects until the quarantine step); CLEARED, RETURNED, REPLACED and DISPOSED release it.
     */
    Optional<Hold> activeHold(UUID lotId);

    /** An active recall that has traced this lot (status FOUND) but not yet quarantined or disposed of it. */
    default Optional<String> foundRecall(UUID lotId) {
        return Optional.empty();
    }
}
