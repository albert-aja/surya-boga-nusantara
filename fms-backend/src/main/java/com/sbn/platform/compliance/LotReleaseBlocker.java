package com.sbn.platform.compliance;

import java.util.Optional;
import java.util.UUID;

/** Platform seam: inventory asks every blocker before releasing a lot to AVAILABLE. Empty means no objection. */
public interface LotReleaseBlocker {
    Optional<String> blockReason(UUID lotId);

    /** True for a hold: it also stops the lot being reserved or issued to production, not only released. */
    default boolean blocksUse() {
        return false;
    }
}
