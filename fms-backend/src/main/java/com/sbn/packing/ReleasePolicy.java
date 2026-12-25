package com.sbn.packing;

import java.util.UUID;

/** Port: facts QA release needs from other modules. */
interface ReleasePolicy {
    /** Does this lot need QA release (BPOM or QA-release flag on its item, or packaging art to match)? */
    boolean qaReleaseApplies(UUID itemId, UUID lotId);

    boolean hasOpenInspection(UUID lotId);

    boolean hasFailedInspection(UUID lotId);
}
