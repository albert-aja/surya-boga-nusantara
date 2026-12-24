package com.sbn.packing;

import com.sbn.platform.compliance.OutputReleaseGate;
import com.sbn.platform.qc.IncomingQcGate;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Adapter over the compliance and QC platform seams. */
@Component
class PlatformReleasePolicy implements ReleasePolicy {

    private final ObjectProvider<OutputReleaseGate> outputGate;
    private final IncomingQcGate qc;

    PlatformReleasePolicy(ObjectProvider<OutputReleaseGate> outputGate, IncomingQcGate qc) {
        this.outputGate = outputGate;
        this.qc = qc;
    }

    @Override
    public boolean qaReleaseApplies(UUID itemId, UUID lotId) {
        return outputGate.stream().anyMatch(g -> g.appliesToLot(itemId, lotId));
    }

    @Override
    public boolean hasOpenInspection(UUID lotId) {
        return qc.hasOpenIncomingInspection(lotId);
    }

    @Override
    public boolean hasFailedInspection(UUID lotId) {
        return qc.hasFailedIncomingInspection(lotId);
    }
}
