package com.pms.platform.compliance;

import java.time.LocalDate;
import java.util.UUID;

/** Platform seam: procurement asks compliance whether a received line may be released, without depending on it. */
public interface ReceivingComplianceGate {

    ComplianceDecision check(UUID factoryId, UUID itemId, UUID supplierId, UUID receiptLineId, LocalDate receiptDate);

    /** Called after the lot exists, for a blocked decision. Idempotent per lot. */
    void openHold(UUID factoryId, UUID lotId, UUID receiptLineId, ComplianceDecision decision);
}
