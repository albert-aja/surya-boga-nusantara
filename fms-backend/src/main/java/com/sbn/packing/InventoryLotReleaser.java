package com.sbn.packing;

import com.sbn.inventory.LotStatusService;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Adapter: releases through LotStatusService, which asks every release blocker (Halal hold, BPOM metadata). */
@Component
class InventoryLotReleaser implements LotReleaser {

    private final LotStatusService lotStatuses;

    InventoryLotReleaser(LotStatusService lotStatuses) {
        this.lotStatuses = lotStatuses;
    }

    @Override
    public void release(UUID lotId, UUID factoryId, String reason) {
        lotStatuses.transitionStatus(lotId, factoryId, "AVAILABLE", "QA_RELEASE", lotId, reason);
    }
}
