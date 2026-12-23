package com.sbn.compliance;

import com.sbn.platform.compliance.ComplianceDecision;
import com.sbn.platform.compliance.LotReleaseBlocker;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Halal holds on lots. While a hold is OPEN, inventory refuses to release the lot. */
@Service
class LotHoldService implements LotReleaseBlocker {

    private final LotHoldStore store;

    LotHoldService(LotHoldStore store) {
        this.store = store;
    }

    @Transactional
    void open(UUID factoryId, UUID lotId, UUID receiptLineId, ComplianceDecision decision) {
        java.util.Optional<LotHold> existing = store.findByLot(lotId);
        if (existing.isPresent()) {
            if (!"OPEN".equals(existing.get().status())) {
                store.reopen(lotId, receiptLineId, String.join(",", decision.flagCodes()), decision.traceId());
            }
            return;
        }
        store.insert(new LotHold(UUID.randomUUID(), factoryId, lotId, receiptLineId,
                String.join(",", decision.flagCodes()), decision.traceId(), "OPEN", null, null, null, null));
    }

    @Override
    public Optional<String> useBlockReason(UUID lotId, UUID docId) {
        return blockReason(lotId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID lotId) {
        return store.findByLot(lotId).filter(h -> "OPEN".equals(h.status()))
                .map(h -> "Lot is on Halal compliance hold (" + h.flagCodes() + "); a Halal override is required");
    }
}
