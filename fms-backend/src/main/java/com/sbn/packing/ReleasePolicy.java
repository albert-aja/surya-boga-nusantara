package com.sbn.packing;

import java.util.UUID;

/** Port: facts QA release needs from other modules. */
interface ReleasePolicy {
    /** Does this item's output need QA release (BPOM or QA-release flag)? */
    boolean qaReleaseApplies(UUID itemId);

    boolean hasOpenInspection(UUID lotId);

    boolean hasFailedInspection(UUID lotId);
}
