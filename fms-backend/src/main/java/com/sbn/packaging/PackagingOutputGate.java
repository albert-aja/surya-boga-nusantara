package com.sbn.packaging;

import com.sbn.platform.compliance.OutputReleaseGate;
import com.sbn.platform.packaging.PackMatchPort;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** A finished lot with packaging art to match is held until QA releases it. */
@Component
class PackagingOutputGate implements OutputReleaseGate {

    private final PackMatchPort match;

    PackagingOutputGate(PackMatchPort match) {
        this.match = match;
    }

    @Override
    public String initialLotStatus(UUID itemId) {
        return initialLotStatus(itemId, null);
    }

    @Override
    public String initialLotStatus(UUID itemId, UUID woId) {
        return match.requiredAtOutput(itemId, woId) ? "QUARANTINE" : "AVAILABLE";
    }

    @Override
    public boolean appliesToLot(UUID itemId, UUID lotId) {
        return match.required(lotId);
    }
}
