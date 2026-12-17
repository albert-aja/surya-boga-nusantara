package com.pms.compliance;

import com.pms.inventory.LotQuery;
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
    ReleaseEligibility releaseEligibility(LotQuery lots, IncomingQcGate qcGate) {
        return lotId -> lots.find(lotId).map(l -> "QUARANTINE".equals(l.status())).orElse(false)
                && !qcGate.hasOpenIncomingInspection(lotId) && !qcGate.hasFailedIncomingInspection(lotId);
    }
}
