package com.sbn.platform.qc;

import java.math.BigDecimal;
import java.util.UUID;

/** Platform seam allowing procurement to query incoming QC plans and open incoming inspections without coupling to com.sbn.qc. */
public interface IncomingQcGate {

    boolean requiresIncomingQc(UUID itemId, UUID categoryId);

    /** True while the lot has an OPEN incoming inspection (so it must stay quarantined until QC decides). */
    boolean hasOpenIncomingInspection(UUID lotId);

    /** True when the lot has a FAILED incoming inspection (QC rejected it). */
    boolean hasFailedIncomingInspection(UUID lotId);

    UUID openIncomingInspection(UUID factoryId, UUID receiptLineId, UUID itemId, UUID lotId, String lotNo, BigDecimal qty, String uom);
}
