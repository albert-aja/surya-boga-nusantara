package com.sbn.platform.packaging;

import java.util.UUID;

/** Platform seam: work orders tell packaging when art must be pinned, and when a lot of printed packaging is made. */
public interface WorkOrderPackagingPort {

    /** What is being released. {@code market} and {@code printedForFactoryId} are the releaser's choices and may be null. */
    record Release(UUID woId, UUID factoryId, UUID itemId, String itemKind, boolean lotTracked,
                   String market, UUID printedForFactoryId, UUID releasedBy) { }

    /** Pins the approved art of the output item, or refuses the release. Runs in the release transaction. */
    void pinAtRelease(Release release);

    /** Records the pinned art on an output lot. Runs in the output transaction. */
    void recordOutputArt(UUID woId, UUID lotId, boolean lotExisted);
}
