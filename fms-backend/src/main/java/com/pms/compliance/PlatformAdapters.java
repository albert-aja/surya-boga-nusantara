package com.pms.compliance;

import com.pms.inventory.LotStatusService;
import com.pms.platform.qc.IncomingQcGate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the compliance ports to inventory and the QC seam. */
@Configuration
class PlatformAdapters {

    @Bean
    LotReleaser lotReleaser(LotStatusService lotStatuses) {
        return (lotId, factoryId, reason) ->
                lotStatuses.transitionStatus(lotId, factoryId, "AVAILABLE", "HALAL_HOLD_OVERRIDE", lotId, reason);
    }

    @Bean
    OpenInspectionCheck openInspectionCheck(IncomingQcGate qcGate) {
        return qcGate::hasOpenIncomingInspection;
    }
}
