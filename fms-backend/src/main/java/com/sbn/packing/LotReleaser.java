package com.sbn.packing;

import java.util.UUID;

/** Port: move a lot to AVAILABLE in inventory (inside the caller's transaction). Inventory may refuse with a coded error. */
interface LotReleaser {
    void release(UUID lotId, UUID factoryId, String reason);

    /** Why other modules would refuse the release. */
    default java.util.List<String> otherBlockReasons(UUID lotId) { return java.util.List.of(); }
}
