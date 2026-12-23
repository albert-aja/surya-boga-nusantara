package com.sbn.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class OutputReleaseGateServiceUnitTest {

    private static final UUID ITEM = UUID.randomUUID();
    private final MemReleaseRuleStore store = new MemReleaseRuleStore();
    private final OutputReleaseGateService gate = new OutputReleaseGateService(store);

    @Test
    void noRulesMeansAvailable() {
        assertThat(gate.initialLotStatus(ITEM)).isEqualTo("AVAILABLE");
    }

    @Test
    void rulesWithBothFlagsOffMeanAvailable() {
        store.upsert(new ReleaseRules(ITEM, false, false, null, null));
        assertThat(gate.initialLotStatus(ITEM)).isEqualTo("AVAILABLE");
    }

    @Test
    void bpomRequiredStartsInQuarantine() {
        store.upsert(new ReleaseRules(ITEM, true, false, "MD 1", null));
        assertThat(gate.initialLotStatus(ITEM)).isEqualTo("QUARANTINE");
    }

    @Test
    void qaReleaseRequiredStartsInQuarantine() {
        store.upsert(new ReleaseRules(ITEM, false, true, null, null));
        assertThat(gate.initialLotStatus(ITEM)).isEqualTo("QUARANTINE");
    }
}
