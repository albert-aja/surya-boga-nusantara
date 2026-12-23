package com.sbn.qc;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecallHoldBlockerUnitTest {

    private final Map<UUID, RecallHoldStore.Hold> holds = new HashMap<>();
    private final RecallHoldBlocker blocker = new RecallHoldBlocker(lot -> Optional.ofNullable(holds.get(lot)));

    @Test
    void aQuarantinedFindingBlocksAndSaysHowToClearIt() {
        UUID lot = UUID.randomUUID();
        holds.put(lot, new RecallHoldStore.Hold("RCL-2026-0007", false));
        String reason = blocker.blockReason(lot).orElseThrow();
        assertThat(reason).contains("RCL-2026-0007").contains("cleared").contains("closed");
    }

    @Test
    void aSubjectLotOnlyLeavesWhenTheRecallIsClosed() {
        UUID lot = UUID.randomUUID();
        holds.put(lot, new RecallHoldStore.Hold("RCL-2026-0009", true));
        String reason = blocker.blockReason(lot).orElseThrow();
        assertThat(reason).contains("RCL-2026-0009").contains("subject").contains("closed");
        assertThat(reason).doesNotContain("cleared");
    }

    @Test
    void otherLotsAndAnEmptyStoreAreNotBlocked() {
        holds.put(UUID.randomUUID(), new RecallHoldStore.Hold("RCL-1", false));
        assertThat(blocker.blockReason(UUID.randomUUID())).isEmpty();
    }
}
