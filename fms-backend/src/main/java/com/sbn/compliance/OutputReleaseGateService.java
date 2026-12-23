package com.sbn.compliance;

import com.sbn.platform.compliance.OutputReleaseGate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Items flagged for BPOM or QA release get their output lots held in quarantine until QA releases them. */
@Service
class OutputReleaseGateService implements OutputReleaseGate {

    private final ReleaseRuleStore store;

    OutputReleaseGateService(ReleaseRuleStore store) {
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public String initialLotStatus(UUID itemId) {
        return store.find(itemId).filter(r -> r.bpomRequired() || r.qaReleaseRequired()).isPresent() ? "QUARANTINE" : "AVAILABLE";
    }
}
