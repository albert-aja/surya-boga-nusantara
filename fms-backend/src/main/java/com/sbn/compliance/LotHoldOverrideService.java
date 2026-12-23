package com.sbn.compliance;

import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets an authorized person override a Halal hold with a written reason. */
@Service
class LotHoldOverrideService {

    static final int MIN_REASON_LENGTH = 10;

    private final LotHoldStore store;
    private final LotReleaser releaser;
    private final ReleaseEligibility eligibility;
    private final Clock clock;

    LotHoldOverrideService(LotHoldStore store, LotReleaser releaser, ReleaseEligibility eligibility, Clock clock) {
        this.store = store;
        this.releaser = releaser;
        this.eligibility = eligibility;
        this.clock = clock;
    }

    /**
     * Takes two people. The first call records the request and leaves the hold OPEN; a call by a different person marks it
     * OVERRIDDEN and releases the lot unless it still waits for QC. A call after that changes nothing.
     */
    @Transactional
    LotHold override(UUID lotId, UUID actor, String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.length() < MIN_REASON_LENGTH) {
            throw new BusinessRuleException("OVERRIDE_REASON_REQUIRED",
                    "A written reason of at least " + MIN_REASON_LENGTH + " characters is required");
        }
        LotHold hold = store.findByLot(lotId).orElseThrow(() -> new NotFoundException("No compliance hold for this lot"));
        if (!"OPEN".equals(hold.status())) return hold;
        if (hold.overrideRequestedBy() == null) {
            store.requestOverride(lotId, why, actor, Instant.now(clock));
            return store.findByLot(lotId).orElse(hold);
        }
        if (hold.overrideRequestedBy().equals(actor)) {
            throw new BusinessRuleException("FOUR_EYES_VIOLATION", "You requested this override; another person must approve it");
        }
        store.markOverridden(lotId, why, actor, Instant.now(clock));
        if (eligibility.canRelease(lotId)) {
            releaser.release(lotId, hold.factoryId(), "Halal hold overridden: " + why);
        }
        return store.findByLot(lotId).orElse(hold);
    }

    @Transactional(readOnly = true)
    LotHold find(UUID lotId) {
        return store.findByLot(lotId).orElseThrow(() -> new NotFoundException("No compliance hold for this lot"));
    }

    @Transactional(readOnly = true)
    List<LotHold> list(UUID factoryId, String status) {
        return store.list(factoryId, status);
    }
}
