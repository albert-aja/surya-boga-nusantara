package com.sbn.compliance;

import com.sbn.inventory.LotQuery;
import com.sbn.platform.compliance.LotReleaseBlocker;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Refuses release of a BPOM-required lot until its registration number, batch code format and expiry are complete. */
@Service
class BpomReleaseBlocker implements LotReleaseBlocker {

    private final ReleaseRuleStore store;
    private final LotQuery lots;

    BpomReleaseBlocker(ReleaseRuleStore store, LotQuery lots) {
        this.store = store;
        this.lots = lots;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID lotId) {
        return lots.find(lotId).flatMap(lot -> store.find(lot.itemId()).map(rules -> {
            List<String> reasons = BpomMetadataCheck.reasons(rules, lot.lotNo(), lot.expiresAt(), lot.manufacturedAt());
            return reasons.isEmpty() ? null : "BPOM metadata incomplete: " + String.join("; ", reasons);
        }));
    }
}
