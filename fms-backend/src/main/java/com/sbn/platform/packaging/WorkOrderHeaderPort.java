package com.sbn.platform.packaging;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Platform seam: packaging reads the few work-order facts it needs. */
public interface WorkOrderHeaderPort {

    record Header(UUID factoryId, UUID itemId, String status) { }

    Optional<Header> find(UUID woId);

    /** The factories of the work orders that output this lot; empty for a lot that was not produced. */
    Set<UUID> producingFactories(UUID lotId);
}
