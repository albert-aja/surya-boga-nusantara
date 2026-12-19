package com.pms.platform.trace;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Platform seam: which posted goods receipt (and supplier) a lot came from, without depending on the procurement module. */
public interface ReceiptLineagePort {

    record ReceiptSource(UUID lotId, UUID receiptId, String receiptNo, UUID supplierId, Instant postedAt) { }

    /** Posted receipt lines for these lots, only for receipts of the visible factories; a lot received on several receipts yields several sources. */
    List<ReceiptSource> sourcesOf(Collection<UUID> lotIds, java.util.Set<UUID> visibleFactories);

    /** Lots received from a supplier on posted receipts with {@code from <= postedAt <= to}. */
    List<UUID> lotsReceivedFrom(UUID supplierId, Instant from, Instant to);

    /** A posted receipt line and the factory of its receipt. */
    record ReceiptLine(UUID lineId, UUID factoryId) { }

    /** The posted receipt lines that received this lot, only for receipts of the visible factories. */
    List<ReceiptLine> receiptLinesOf(UUID lotId, java.util.Set<UUID> visibleFactories);
}
