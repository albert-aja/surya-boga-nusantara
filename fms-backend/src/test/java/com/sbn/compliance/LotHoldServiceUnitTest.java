package com.sbn.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.platform.compliance.ComplianceDecision;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LotHoldServiceUnitTest {

    private static final UUID FACTORY = UUID.randomUUID();
    private final MemHoldStore store = new MemHoldStore();
    private final LotHoldService service = new LotHoldService(store);
    private final ComplianceDecision blocked = new ComplianceDecision(true, List.of("HALAL_CERT_MISSING"), UUID.randomUUID());

    @Test
    void openHoldBlocksRelease() {
        UUID lot = UUID.randomUUID();
        service.open(FACTORY, lot, UUID.randomUUID(), blocked);
        assertThat(service.blockReason(lot)).isPresent().get().asString().contains("HALAL_CERT_MISSING");
    }

    @Test
    void noHoldMeansReleaseAllowed() {
        assertThat(service.blockReason(UUID.randomUUID())).isEmpty();
    }

    @Test
    void overriddenHoldAllowsRelease() {
        UUID lot = UUID.randomUUID();
        service.open(FACTORY, lot, UUID.randomUUID(), blocked);
        store.markOverridden(lot, "approved by QA manager", UUID.randomUUID(), java.time.Instant.now());
        assertThat(service.blockReason(lot)).isEmpty();
    }

    @Test
    void openingTwiceForOneLotIsIdempotent() {
        UUID lot = UUID.randomUUID();
        service.open(FACTORY, lot, UUID.randomUUID(), blocked);
        service.open(FACTORY, lot, UUID.randomUUID(), blocked);
        assertThat(store.rows).hasSize(1);
    }

    @Test
    void reusedLotNumberReopensAnOverriddenHold() {
        UUID lot = UUID.randomUUID();
        service.open(FACTORY, lot, UUID.randomUUID(), blocked);
        store.markOverridden(lot, "approved by QA manager", UUID.randomUUID(), java.time.Instant.now());
        assertThat(service.blockReason(lot)).isEmpty();
        UUID newLine = UUID.randomUUID();
        service.open(FACTORY, lot, newLine, blocked);
        assertThat(service.blockReason(lot)).isPresent();
        assertThat(store.findByLot(lot).orElseThrow().receiptLineId()).isEqualTo(newLine);
        assertThat(store.rows).hasSize(1);
    }
}
