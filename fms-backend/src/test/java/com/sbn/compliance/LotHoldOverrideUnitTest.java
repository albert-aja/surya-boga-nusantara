package com.sbn.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.platform.compliance.ComplianceDecision;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LotHoldOverrideUnitTest {

    private static final UUID FACTORY = UUID.randomUUID(), ACTOR = UUID.randomUUID();
    private final MemHoldStore store = new MemHoldStore();
    private final LotHoldService holds = new LotHoldService(store);
    private final List<UUID> released = new ArrayList<>();
    private final Set<UUID> notReleasable = new java.util.HashSet<>();
    private final LotHoldOverrideService service = new LotHoldOverrideService(store, (lot, factory, reason) -> {
        // the hold must already be overridden when inventory is asked to release
        assertThat(holds.blockReason(lot)).isEmpty();
        released.add(lot);
    }, lot -> !notReleasable.contains(lot), Clock.fixed(Instant.parse("2026-12-17T00:00:00Z"), ZoneOffset.UTC));

    private UUID heldLot() {
        UUID lot = UUID.randomUUID();
        holds.open(FACTORY, lot, UUID.randomUUID(), new ComplianceDecision(true, List.of("HALAL_CERT_MISSING"), UUID.randomUUID()));
        return lot;
    }

    @Test
    void shortOrBlankReasonIsRejected() {
        UUID lot = heldLot();
        assertThatThrownBy(() -> service.override(lot, ACTOR, "   ")).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.override(lot, ACTOR, "too short")).isInstanceOf(BusinessRuleException.class);
        assertThat(holds.blockReason(lot)).isPresent();
    }

    private static final UUID SECOND = UUID.randomUUID();

    private LotHold overrideByTwo(UUID lot) {
        service.override(lot, ACTOR, "QA manager accepted supplier letter");
        return service.override(lot, SECOND, "second person checked the letter");
    }

    @Test
    void firstPersonOnlyRequestsTheOverride() {
        UUID lot = heldLot();
        LotHold h = service.override(lot, ACTOR, "QA manager accepted supplier letter");
        assertThat(h.status()).isEqualTo("OPEN");
        assertThat(h.overrideRequestedBy()).isEqualTo(ACTOR);
        assertThat(holds.blockReason(lot)).isPresent();
        assertThat(released).isEmpty();
    }

    @Test
    void samePersonCannotApproveTheirOwnRequest() {
        UUID lot = heldLot();
        service.override(lot, ACTOR, "QA manager accepted supplier letter");
        assertThatThrownBy(() -> service.override(lot, ACTOR, "approving it myself now"))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("FOUR_EYES_VIOLATION");
        assertThat(released).isEmpty();
    }

    @Test
    void secondPersonOverridesAndReleasesTheLot() {
        UUID lot = heldLot();
        LotHold h = overrideByTwo(lot);
        assertThat(h.status()).isEqualTo("OVERRIDDEN");
        assertThat(h.overrideRequestedBy()).isEqualTo(ACTOR);
        assertThat(h.overriddenBy()).isEqualTo(SECOND);
        assertThat(h.overriddenAt()).isEqualTo(Instant.parse("2026-12-17T00:00:00Z"));
        assertThat(released).containsExactly(lot);
    }

    @Test
    void overrideAfterItIsDoneIsANoOp() {
        UUID lot = heldLot();
        overrideByTwo(lot);
        LotHold again = service.override(lot, UUID.randomUUID(), "another long enough reason");
        assertThat(again.overriddenBy()).isEqualTo(SECOND);
        assertThat(released).hasSize(1);
    }

    @Test
    void unknownLotIsNotFound() {
        assertThatThrownBy(() -> service.override(UUID.randomUUID(), ACTOR, "a long enough reason"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void lotNotEligibleForReleaseStaysWhereItIs() {
        UUID lot = heldLot();
        notReleasable.add(lot); // e.g. waiting for QC, QC-rejected, or no longer in quarantine
        LotHold h = overrideByTwo(lot);
        assertThat(h.status()).isEqualTo("OVERRIDDEN");
        assertThat(released).isEmpty();
    }
}
