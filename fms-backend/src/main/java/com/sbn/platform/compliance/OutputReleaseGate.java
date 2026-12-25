package com.sbn.platform.compliance;

import java.util.UUID;

/** Platform seam: work-order output asks which initial status a new finished-goods lot of this item must get. */
public interface OutputReleaseGate {

    /** "QUARANTINE" when the item needs QA release before stock is usable; otherwise "AVAILABLE". */
    String initialLotStatus(UUID itemId);

    /** The same for the output of one work order, whose own facts may hold the lot back. */
    default String initialLotStatus(UUID itemId, UUID woId) {
        return initialLotStatus(itemId);
    }

    /** Does this existing lot wait for QA release? Every gate is asked and any yes wins. */
    default boolean appliesToLot(UUID itemId, UUID lotId) {
        return "QUARANTINE".equals(initialLotStatus(itemId));
    }
}
