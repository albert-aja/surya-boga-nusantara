package com.pms.compliance;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

class MemHoldStore implements LotHoldStore {
    final List<LotHold> rows = new ArrayList<>();

    public Optional<LotHold> findByLot(UUID lotId) { return rows.stream().filter(h -> h.lotId().equals(lotId)).findFirst(); }
    public void insert(LotHold h) { rows.add(h); }
    public void requestOverride(UUID lotId, String reason, UUID by, Instant at) {
        LotHold h = findByLot(lotId).orElseThrow();
        rows.set(rows.indexOf(h), new LotHold(h.id(), h.factoryId(), h.lotId(), h.receiptLineId(), h.flagCodes(), h.traceId(),
                "OPEN", reason, null, null, by));
    }
    public void markOverridden(UUID lotId, String reason, UUID by, Instant at) {
        LotHold h = findByLot(lotId).orElseThrow();
        rows.set(rows.indexOf(h), new LotHold(h.id(), h.factoryId(), h.lotId(), h.receiptLineId(), h.flagCodes(), h.traceId(),
                "OVERRIDDEN", reason, by, at, h.overrideRequestedBy()));
    }
    public void reopen(UUID lotId, UUID receiptLineId, String flagCodes, UUID traceId) {
        LotHold h = findByLot(lotId).orElseThrow();
        rows.set(rows.indexOf(h), new LotHold(h.id(), h.factoryId(), h.lotId(), receiptLineId, flagCodes, traceId, "OPEN", null, null, null, null));
    }
    public List<LotHold> list(UUID factoryId, String status) {
        return rows.stream().filter(h -> h.factoryId().equals(factoryId) && (status == null || h.status().equals(status))).toList();
    }
}
