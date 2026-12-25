package com.sbn.packing;

import java.util.UUID;

/** Port: move a lot to AVAILABLE in inventory (inside the caller's transaction). Inventory may refuse with a coded error. */
interface LotReleaser {
    void release(UUID lotId, UUID factoryId, String reason);

    /** One blocker's refusal. {@code packCheck} marks our own, which the release service may have listed already. */
    record Refusal(String reason, boolean packCheck) { }

    default java.util.List<Refusal> refusals(UUID lotId) { return java.util.List.of(); }
}
