package com.sbn.packing;

import com.sbn.inventory.LotStatusService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Adapter: releases through LotStatusService, which asks every release blocker (Halal hold, BPOM metadata). */
@Component
class InventoryLotReleaser implements LotReleaser {

    private final LotStatusService lotStatuses;

    private final PackCheckReleaseBlocker packChecks;

    InventoryLotReleaser(LotStatusService lotStatuses, PackCheckReleaseBlocker packChecks) {
        this.packChecks = packChecks;
        this.lotStatuses = lotStatuses;
    }

    @Override
    public void release(UUID lotId, UUID factoryId, String reason) {
        lotStatuses.transitionStatus(lotId, factoryId, "AVAILABLE", "QA_RELEASE", lotId, reason);
    }

    /** The pack checks are left out: the release service lists those itself, each with its own code. */
    @Override
    public List<String> otherBlockReasons(UUID lotId) {
        String own = packChecks.blockReason(lotId).orElse(null);
        return lotStatuses.releaseBlockReasons(lotId).stream().filter(reason -> !reason.equals(own)).toList();
    }
}
