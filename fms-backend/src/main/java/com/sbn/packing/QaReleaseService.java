package com.sbn.packing;

import com.sbn.platform.packaging.PackMatchPort;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.ConflictException;
import com.sbn.platform.web.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** QA release of a quarantined finished-goods lot: needs passing pack checks where profiles apply, then inventory's own gates. */
@Service
class QaReleaseService {

    static final int MIN_NOTE_LENGTH = 10;

    private final LotLookup lots;
    private final PackCheckStore store;
    private final ProcessProfileService profiles;
    private final LotReleaser releaser;
    private final ReleasePolicy policy;
    private final Clock clock;
    private final PackMatchPort packaging;

    QaReleaseService(LotLookup lots, PackCheckStore store, ProcessProfileService profiles, LotReleaser releaser, ReleasePolicy policy, Clock clock,
                     PackMatchPort packaging) {
        this.packaging = packaging;
        this.lots = lots;
        this.store = store;
        this.profiles = profiles;
        this.releaser = releaser;
        this.policy = policy;
        this.clock = clock;
    }

    @Transactional
    LotRef release(UUID factoryId, UUID lotId, String note, UUID by) {
        LotRef lot = lots.find(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        if (!lot.factoryIds().contains(factoryId)) throw new NotFoundException("Lot not found");
        if (!"QUARANTINE".equals(lot.status())) {
            throw new ConflictException("LOT_NOT_IN_QUARANTINE", "Only a QUARANTINE lot can be released (status is " + lot.status() + ")");
        }
        String why = note == null ? "" : note.trim();
        if (why.length() < MIN_NOTE_LENGTH) {
            throw new BusinessRuleException("RELEASE_NOTE_REQUIRED", "A release note of at least " + MIN_NOTE_LENGTH + " characters is required");
        }
        if (!policy.qaReleaseApplies(lot.itemId(), lotId)) {
            throw new BusinessRuleException("ITEM_NOT_QA_FLAGGED", "This item is not flagged for QA release; use the normal QC route");
        }
        if (policy.hasOpenInspection(lotId)) {
            throw new BusinessRuleException("QC_INSPECTION_OPEN", "The lot still has an open quality inspection");
        }
        if (policy.hasFailedInspection(lotId)) {
            throw new BusinessRuleException("QC_INSPECTION_FAILED", "The lot has a failed quality inspection");
        }
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        requireCheck(factoryId, lot, today, PackCheckService.NET_WEIGHT, "NET_WEIGHT", by);
        requireCheck(factoryId, lot, today, PackCheckService.MAP, "MAP_GAS", by);
        requireMatch(lotId, by);
        releaser.release(lotId, factoryId, "QA release: " + why);
        return new LotRef(lot.lotId(), lot.itemId(), "AVAILABLE", lot.factoryIds());
    }

    private void requireMatch(UUID lotId, UUID by) {
        if (!packaging.required(lotId)) return;
        PackCheck latest = store.latest(lotId, PackCheckService.PACKAGING_MATCH)
                .orElseThrow(() -> new BusinessRuleException("PACK_CHECK_REQUIRED", "A PACKAGING_MATCH check is required before release"));
        if (latest.blocking()) {
            throw new BusinessRuleException("BLOCKING_PACK_CHECK", "The latest PACKAGING_MATCH check is blocking (" + latest.flagCodes() + ")");
        }
        if (packaging.lastLineChange(lotId).map(at -> at.isAfter(latest.createdAt())).orElse(false)) {
            throw new BusinessRuleException("PACK_CHECK_STALE", "The PACKAGING_MATCH check is out of date; check the line again");
        }
        if (store.recordedBy(latest.id()).filter(by::equals).isPresent()) {
            throw new BusinessRuleException("FOUR_EYES_VIOLATION", "The PACKAGING_MATCH check was recorded by you; another person must release the lot");
        }
    }

    private void requireCheck(UUID factoryId, LotRef lot, LocalDate today, String checkType, String ruleCode, UUID by) {
        java.util.Optional<PackCheck> latest = store.latest(lot.lotId(), checkType);
        // a blocking check always blocks, even if its profile has since been retired or replaced
        if (latest.isPresent() && latest.get().blocking()) {
            throw new BusinessRuleException("BLOCKING_PACK_CHECK", "The latest " + checkType + " check is blocking (" + latest.get().flagCodes() + ")");
        }
        if (latest.isPresent() && store.recordedBy(latest.get().id()).filter(by::equals).isPresent()) {
            throw new BusinessRuleException("FOUR_EYES_VIOLATION", "The " + checkType + " check was recorded by you; another person must release the lot");
        }
        if (latest.isEmpty() && profiles.resolveActive(factoryId, ruleCode, lot.itemId(), today).isPresent()) {
            throw new BusinessRuleException("PACK_CHECK_REQUIRED", "A " + checkType + " check is required before release");
        }
    }
}
