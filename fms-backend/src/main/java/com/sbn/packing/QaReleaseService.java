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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
    private static final java.util.Set<String> PACK_CODES =
            java.util.Set.of("PACK_CHECK_REQUIRED", "BLOCKING_PACK_CHECK", "PACK_CHECK_STALE", "FOUR_EYES_VIOLATION");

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
        if (!"QUARANTINE".equals(lot.status())) throw new ConflictException("LOT_NOT_IN_QUARANTINE", notInQuarantine(lot));
        String why = note == null ? "" : note.trim();
        if (why.length() < MIN_NOTE_LENGTH) {
            throw new BusinessRuleException("RELEASE_NOTE_REQUIRED", "A release note of at least " + MIN_NOTE_LENGTH + " characters is required");
        }
        List<ReleaseProblem> problems = problems(factoryId, lot, by);
        if (!problems.isEmpty()) throw new BusinessRuleException(problems.getFirst().code(), problems.getFirst().message());
        releaser.release(lotId, factoryId, "QA release: " + why);
        return new LotRef(lot.lotId(), lot.itemId(), "AVAILABLE", lot.factoryIds());
    }

    /** Everything that would refuse this person's release now. The note is not looked at. */
    @Transactional(readOnly = true)
    List<ReleaseProblem> eligibility(UUID factoryId, UUID lotId, UUID by) {
        LotRef lot = lots.find(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        if (!lot.factoryIds().contains(factoryId)) throw new NotFoundException("Lot not found");
        if (!"QUARANTINE".equals(lot.status())) return List.of(new ReleaseProblem("LOT_NOT_IN_QUARANTINE", notInQuarantine(lot)));
        List<ReleaseProblem> problems = new ArrayList<>(problems(factoryId, lot, by));
        // Our own pack blocker repeats what is listed above, unless it looked further: a profile in another factory.
        boolean packListed = problems.stream().anyMatch(p -> PACK_CODES.contains(p.code()));
        releaser.refusals(lotId).stream().filter(r -> !r.packCheck() || !packListed)
                .forEach(r -> problems.add(new ReleaseProblem("RELEASE_BLOCKED", r.reason())));
        return problems;
    }

    private static String notInQuarantine(LotRef lot) {
        return "Only a QUARANTINE lot can be released (status is " + lot.status() + ")";
    }

    /** The one list both the release and its dry run go by, in the order the release reports them. */
    private List<ReleaseProblem> problems(UUID factoryId, LotRef lot, UUID by) {
        UUID lotId = lot.lotId();
        List<ReleaseProblem> problems = new ArrayList<>();
        if (!policy.qaReleaseApplies(lot.itemId(), lotId)) {
            problems.add(new ReleaseProblem("ITEM_NOT_QA_FLAGGED", "This item is not flagged for QA release; use the normal QC route"));
        }
        if (policy.hasOpenInspection(lotId)) {
            problems.add(new ReleaseProblem("QC_INSPECTION_OPEN", "The lot still has an open quality inspection"));
        }
        if (policy.hasFailedInspection(lotId)) {
            problems.add(new ReleaseProblem("QC_INSPECTION_FAILED", "The lot has a failed quality inspection"));
        }
        LocalDate today = LocalDate.ofInstant(Instant.now(clock), ZoneOffset.UTC);
        requireCheck(factoryId, lot, today, PackCheckService.NET_WEIGHT, "NET_WEIGHT", by).ifPresent(problems::add);
        requireCheck(factoryId, lot, today, PackCheckService.MAP, "MAP_GAS", by).ifPresent(problems::add);
        requireMatch(lotId, by).ifPresent(problems::add);
        return problems;
    }

    private Optional<ReleaseProblem> requireMatch(UUID lotId, UUID by) {
        if (!packaging.required(lotId)) return Optional.empty();
        Optional<PackCheck> latest = store.latest(lotId, PackCheckService.PACKAGING_MATCH);
        if (latest.isEmpty()) return problem("PACK_CHECK_REQUIRED", "A PACKAGING_MATCH check is required before release");
        if (latest.get().blocking()) {
            return problem("BLOCKING_PACK_CHECK", "The latest PACKAGING_MATCH check is blocking (" + latest.get().flagCodes() + ")");
        }
        if (store.outOfDate(latest.get().id(), packaging.lineState(lotId))) {
            return problem("PACK_CHECK_STALE", "The PACKAGING_MATCH check is out of date; check the line again");
        }
        if (store.recordedBy(latest.get().id()).filter(by::equals).isPresent()) {
            return problem("FOUR_EYES_VIOLATION", "The PACKAGING_MATCH check was recorded by you; another person must release the lot");
        }
        return Optional.empty();
    }

    private Optional<ReleaseProblem> requireCheck(UUID factoryId, LotRef lot, LocalDate today, String checkType, String ruleCode, UUID by) {
        Optional<PackCheck> latest = store.latest(lot.lotId(), checkType);
        // a blocking check always blocks, even if its profile has since been retired or replaced
        if (latest.isPresent() && latest.get().blocking()) {
            return problem("BLOCKING_PACK_CHECK", "The latest " + checkType + " check is blocking (" + latest.get().flagCodes() + ")");
        }
        if (latest.isPresent() && store.recordedBy(latest.get().id()).filter(by::equals).isPresent()) {
            return problem("FOUR_EYES_VIOLATION", "The " + checkType + " check was recorded by you; another person must release the lot");
        }
        if (latest.isEmpty() && profiles.resolveActive(factoryId, ruleCode, lot.itemId(), today).isPresent()) {
            return problem("PACK_CHECK_REQUIRED", "A " + checkType + " check is required before release");
        }
        return Optional.empty();
    }

    private static Optional<ReleaseProblem> problem(String code, String message) {
        return Optional.of(new ReleaseProblem(code, message));
    }
}
