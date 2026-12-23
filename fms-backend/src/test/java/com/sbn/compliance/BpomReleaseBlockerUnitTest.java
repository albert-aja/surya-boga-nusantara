package com.sbn.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.inventory.LotQuery;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BpomReleaseBlockerUnitTest {

    private static final UUID ITEM = UUID.randomUUID(), LOT = UUID.randomUUID();
    private final MemReleaseRuleStore store = new MemReleaseRuleStore();
    private String lotNo = "PRD-2612-001";
    private Instant expiry = Instant.parse("2027-12-01T00:00:00Z");
    private final LotQuery lots = new LotQuery() {
        public Optional<LotInfo> find(UUID id) {
            return id.equals(LOT) ? Optional.of(new LotInfo(LOT, ITEM, lotNo, expiry, "QUARANTINE", Instant.parse("2026-12-01T08:00:00Z"))) : Optional.empty();
        }
        public java.util.Set<UUID> factoriesHolding(UUID id) { return java.util.Set.of(); }
    };
    private final BpomReleaseBlocker blocker = new BpomReleaseBlocker(store, lots);

    @Test
    void noRulesMeansNoObjection() {
        assertThat(blocker.blockReason(LOT)).isEmpty();
    }

    @Test
    void incompleteMetadataBlocksWithAReason() {
        store.upsert(new ReleaseRules(ITEM, true, false, null, "PRD-\\d{4}-\\d{3}"));
        assertThat(blocker.blockReason(LOT)).isPresent().get().asString().startsWith("BPOM metadata incomplete");
    }

    @Test
    void completeMetadataReleases() {
        store.upsert(new ReleaseRules(ITEM, true, false, "MD 1", "PRD-\\d{4}-\\d{3}"));
        assertThat(blocker.blockReason(LOT)).isEmpty();
    }

    @Test
    void wrongBatchFormatBlocks() {
        lotNo = "BAD";
        store.upsert(new ReleaseRules(ITEM, true, false, "MD 1", "PRD-\\d{4}-\\d{3}"));
        assertThat(blocker.blockReason(LOT)).isPresent();
    }

    @Test
    void unknownLotIsNoObjection() {
        store.upsert(new ReleaseRules(ITEM, true, false, null, null));
        assertThat(blocker.blockReason(UUID.randomUUID())).isEmpty();
    }
}
