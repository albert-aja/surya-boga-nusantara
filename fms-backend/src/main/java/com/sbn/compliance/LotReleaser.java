package com.sbn.compliance;

import java.util.UUID;

/** Port: move a lot to AVAILABLE in inventory. Must run inside the caller's transaction. */
interface LotReleaser {
    void release(UUID lotId, UUID factoryId, String reason);
}
