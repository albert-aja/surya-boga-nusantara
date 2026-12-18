package com.pms.qc;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecallHoldBlockerUnitTest {

    private final Map<UUID, String> holds = new HashMap<>();
    private final RecallHoldBlocker blocker = new RecallHoldBlocker(lot -> Optional.ofNullable(holds.get(lot)));

    @Test
    void lotUnderAnActiveRecallIsBlockedWithTheRecallNumber() {
        UUID lot = UUID.randomUUID();
        holds.put(lot, "RCL-2026-0007");
        assertThat(blocker.blockReason(lot)).isPresent().get().asString().contains("RCL-2026-0007").contains("recall");
    }

    @Test
    void otherLotsAndUnknownLotsAreNotBlocked() {
        holds.put(UUID.randomUUID(), "RCL-1");
        assertThat(blocker.blockReason(UUID.randomUUID())).isEmpty();
    }

    @Test
    void anEmptyStoreBlocksNothing() {
        assertThat(blocker.blockReason(UUID.randomUUID())).isEmpty();
    }
}
