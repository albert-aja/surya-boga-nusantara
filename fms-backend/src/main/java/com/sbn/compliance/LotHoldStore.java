package com.sbn.compliance;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface LotHoldStore {
    Optional<LotHold> findByLot(UUID lotId);

    void insert(LotHold hold);

    /** A new receipt reused a lot number whose earlier hold was overridden: make the hold OPEN again. */
    void reopen(UUID lotId, UUID receiptLineId, String flagCodes, UUID traceId);

    /** First of the two signatures: the hold stays OPEN until a different person approves. */
    void requestOverride(UUID lotId, String reason, UUID by, Instant at);

    void markOverridden(UUID lotId, String reason, UUID by, Instant at);

    List<LotHold> list(UUID factoryId, String status);
}
