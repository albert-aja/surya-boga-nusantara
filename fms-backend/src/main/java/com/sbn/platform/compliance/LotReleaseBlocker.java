package com.sbn.platform.compliance;

import java.util.Optional;
import java.util.UUID;

/** Platform seam: inventory asks every blocker before releasing a lot to AVAILABLE. Empty means no objection. */
public interface LotReleaseBlocker {
    Optional<String> blockReason(UUID lotId);

    /**
     * Why the lot must not be reserved or issued for document {@code docId} (a work order; null when unknown).
     * Holds override this; blockers that only concern release leave it empty.
     */
    default Optional<String> useBlockReason(UUID lotId, UUID docId) {
        return Optional.empty();
    }

    /** True when this hold exists precisely so that {@code docId} can work on the lot (rework), even while quarantined. */
    default boolean permitsIssue(UUID lotId, UUID docId) {
        return false;
    }
}
