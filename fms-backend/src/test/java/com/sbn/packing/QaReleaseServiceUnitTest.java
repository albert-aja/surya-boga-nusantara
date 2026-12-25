package com.sbn.packing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.profile.ProfileTestSupport;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.ConflictException;
import com.sbn.platform.web.NotFoundException;
import com.sbn.support.InMemoryProfileRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QaReleaseServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T03:00:00Z"), ZoneOffset.UTC);
    private static final UUID FACTORY = UUID.randomUUID(), ITEM = UUID.randomUUID(), LOT = UUID.randomUUID(), USER = UUID.randomUUID(), CHECKER = UUID.randomUUID();
    private static final String NOTE = "QA reviewed the batch record";

    private String lotStatus = "QUARANTINE";
    private final PackCheckServiceUnitTest.MemStore store = new PackCheckServiceUnitTest.MemStore();
    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final List<String> released = new ArrayList<>();
    private RuntimeException releaseFailure;
    private final LotReleaser releaser = (lotId, factoryId, reason) -> {
        if (releaseFailure != null) throw releaseFailure;
        released.add(lotId + "|" + reason);
    };
    private final LotLookup lots = id -> id.equals(LOT) ? Optional.of(new LotRef(LOT, ITEM, lotStatus, java.util.Set.of(FACTORY))) : Optional.empty();
    private boolean flagged = true, openInspection = false, failedInspection = false;
    private final ReleasePolicy policy = new ReleasePolicy() {
        public boolean qaReleaseApplies(UUID itemId, UUID lotId) { return flagged; }
        public boolean hasOpenInspection(UUID lotId) { return openInspection; }
        public boolean hasFailedInspection(UUID lotId) { return failedInspection; }
    };
    private final QaReleaseService service = new QaReleaseService(lots, store, profiles, releaser, policy, CLOCK, new NoPackMatch());

    private void activate(String rule) {
        ProcessProfile p = profiles.create(FACTORY, rule, null, LocalDate.of(2026, 1, 1),
                Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5, "o2MaxPct", 2.0));
        ProfileTestSupport.activate(profiles, p.getId());
    }

    private void check(String type, boolean blocking) {
        store.insert(new PackCheck(UUID.randomUUID(), FACTORY, LOT, ITEM, type, UUID.randomUUID(), blocking ? "X" : "", blocking,
                Instant.now(CLOCK), null), CHECKER);
    }

    @Test
    void unknownLotAndWrongStatusAreRejected() {
        assertThatThrownBy(() -> service.release(FACTORY, UUID.randomUUID(), NOTE, USER)).isInstanceOf(NotFoundException.class);
        lotStatus = "AVAILABLE";
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(ConflictException.class).extracting("code").isEqualTo("LOT_NOT_IN_QUARANTINE");
    }

    @Test
    void whoeverRecordedTheLatestCheckCannotReleaseTheLot() {
        activate("NET_WEIGHT");
        check(PackCheckService.NET_WEIGHT, false);
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, CHECKER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("FOUR_EYES_VIOLATION");
        assertThat(released).isEmpty();
    }

    @Test
    void noteIsRequired() {
        assertThatThrownBy(() -> service.release(FACTORY, LOT, "short", USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("RELEASE_NOTE_REQUIRED");
        assertThatThrownBy(() -> service.release(FACTORY, LOT, null, USER)).isInstanceOf(BusinessRuleException.class);
        assertThat(released).isEmpty();
    }

    @Test
    void itemWithNoPackProfilesNeedsNoChecks() {
        service.release(FACTORY, LOT, NOTE, USER);
        assertThat(released).hasSize(1);
        assertThat(released.get(0)).contains(NOTE);
    }

    @Test
    void activeNetWeightProfileRequiresAPassingCheck() {
        activate("NET_WEIGHT");
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("PACK_CHECK_REQUIRED");
        check("NET_WEIGHT", true);
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("BLOCKING_PACK_CHECK");
        assertThat(released).isEmpty();
    }

    @Test
    void latestCheckDecides() {
        activate("NET_WEIGHT");
        check("NET_WEIGHT", true);
        check("NET_WEIGHT", false);
        service.release(FACTORY, LOT, NOTE, USER);
        assertThat(released).hasSize(1);
    }

    @Test
    void aBlockingCheckAfterAPassingOneRefusesRelease() {
        activate("NET_WEIGHT");
        check("NET_WEIGHT", false);
        check("NET_WEIGHT", true);
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("BLOCKING_PACK_CHECK");
    }

    @Test
    void bothProfilesNeedBothChecks() {
        activate("NET_WEIGHT");
        activate("MAP_GAS");
        check("NET_WEIGHT", false);
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("MAP").extracting("code").isEqualTo("PACK_CHECK_REQUIRED");
        check("MAP", false);
        service.release(FACTORY, LOT, NOTE, USER);
        assertThat(released).hasSize(1);
    }

    @Test
    void inventoryRefusalPassesThroughWithItsCode() {
        releaseFailure = new BusinessRuleException("LOT_ON_COMPLIANCE_HOLD", "held for Halal");
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("LOT_ON_COMPLIANCE_HOLD");
    }

    @Test
    void itemNotFlaggedForQaReleaseIsRefused() {
        flagged = false;
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("ITEM_NOT_QA_FLAGGED");
        assertThat(released).isEmpty();
    }

    @Test
    void openOrFailedIncomingInspectionRefusesRelease() {
        openInspection = true;
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("QC_INSPECTION_OPEN");
        openInspection = false;
        failedInspection = true;
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("QC_INSPECTION_FAILED");
        assertThat(released).isEmpty();
    }

    @Test
    void aBlockingLatestCheckBlocksEvenWhenNoProfileIsActiveAnymore() {
        check("NET_WEIGHT", true); // no profile activated: it was retired or is not effective yet
        assertThatThrownBy(() -> service.release(FACTORY, LOT, NOTE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("BLOCKING_PACK_CHECK");
    }

    @Test
    void claimedFactoryMustHoldTheLot() {
        assertThatThrownBy(() -> service.release(UUID.randomUUID(), LOT, NOTE, USER)).isInstanceOf(NotFoundException.class);
        assertThat(released).isEmpty();
    }

    @Test
    void theDryRunShowsAPackBlockerItDidNotListItself() {
        LotReleaser holding = new LotReleaser() {
            @Override public void release(UUID lotId, UUID factoryId, String reason) { }
            @Override public java.util.List<Refusal> refusals(UUID lotId) {
                return java.util.List.of(new Refusal("Held by another factory's profile", true));
            }
        };
        var dryRun = new QaReleaseService(lots, store, profiles, holding, policy, CLOCK, new NoPackMatch());
        assertThat(dryRun.eligibility(FACTORY, LOT, CHECKER)).extracting(ReleaseProblem::message)
                .containsExactly("Held by another factory's profile");
    }
}
