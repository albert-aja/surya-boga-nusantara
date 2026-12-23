package com.pms.platform.compliance;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Platform seam: compliance facts about a lot (Halal holds, item compliance), for read models such as the lot page. */
public interface LotComplianceLookup {

    record HoldView(UUID lotId, UUID factoryId, UUID receiptLineId, List<String> flagCodes, String status,
                    String overrideReason, Instant createdAt, boolean overrideRequested) { }

    /** {@code bpomRegNo} is null when the item has none. */
    record ItemCompliance(boolean halalRequired, boolean qaReleaseRequired, String bpomRegNo) { }

    /** The lot's compliance holds (OPEN and OVERRIDDEN), only for the visible factories. */
    List<HoldView> holdsFor(UUID lotId, Set<UUID> visibleFactories);

    /** Compliance settings of an item; all-false defaults when it has no rows. */
    ItemCompliance forItem(UUID itemId);
}
