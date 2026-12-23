package com.pms.qc;

import com.pms.platform.compliance.LotReleaseBlocker;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A lot under an active recall cannot go back to AVAILABLE by any route that uses LotStatusService. */
@Service
class RecallHoldBlocker implements LotReleaseBlocker {

    private final RecallHoldStore store;

    RecallHoldBlocker(RecallHoldStore store) {
        this.store = store;
    }

    @Override
    public boolean blocksUse() {
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID lotId) {
        return store.activeHold(lotId).map(h -> h.viaSubject()
                ? "Lot is a subject of recall " + h.recallNo() + "; it can only be released after the recall is closed"
                : "Lot is under recall " + h.recallNo() + "; it can be released after its finding is cleared, returned, replaced or disposed, "
                        + "or after the recall is closed");
    }
}
