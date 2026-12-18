package com.pms.packing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PackCheckReleaseBlockerUnitTest {

    private static final UUID FACTORY = UUID.randomUUID(), ITEM = UUID.randomUUID(), LOT = UUID.randomUUID();
    private final PackCheckServiceUnitTest.MemStore store = new PackCheckServiceUnitTest.MemStore();
    private final LotLookup lots = id -> id.equals(LOT) ? Optional.of(new LotRef(LOT, ITEM, "QUARANTINE")) : Optional.empty();
    private final PackCheckReleaseBlocker blocker = new PackCheckReleaseBlocker(store, lots);

    private void check(String type, boolean blocking) {
        store.insert(new PackCheck(UUID.randomUUID(), FACTORY, LOT, ITEM, type, UUID.randomUUID(), blocking ? "UNDERWEIGHT_LEGAL_STOP" : "",
                blocking, Instant.now(), null), UUID.randomUUID());
    }

    @Test
    void noChecksMeansNoObjection() {
        assertThat(blocker.blockReason(LOT)).isEmpty();
        assertThat(blocker.blockReason(UUID.randomUUID())).isEmpty();
    }

    @Test
    void aBlockingLatestCheckBlocksAnyRouteToAvailable() {
        check("NET_WEIGHT", true);
        assertThat(blocker.blockReason(LOT)).isPresent().get().asString().contains("NET_WEIGHT").contains("UNDERWEIGHT_LEGAL_STOP");
    }

    @Test
    void aLaterPassingCheckClearsIt() {
        check("MAP", true);
        check("MAP", false);
        assertThat(blocker.blockReason(LOT)).isEmpty();
    }

    @Test
    void eachCheckTypeIsJudgedOnItsOwnLatest() {
        check("NET_WEIGHT", false);
        check("MAP", true);
        assertThat(blocker.blockReason(LOT)).isPresent().get().asString().contains("MAP");
    }
}
