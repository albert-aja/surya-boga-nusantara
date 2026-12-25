package com.sbn.platform.packaging;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Platform seam: packaging reads the few work-order facts it needs. */
public interface WorkOrderHeaderPort {

    record Header(UUID factoryId, UUID itemId, String status) { }

    Optional<Header> find(UUID woId);

    /** The factories of the work orders that output this lot; empty for a lot that was not produced. */
    Set<UUID> producingFactories(UUID lotId);

    /** The work orders that output this lot, oldest first. */
    List<UUID> producingWorkOrders(UUID lotId);

    /** The lots still with this work order: issued minus returned is above zero. */
    Set<UUID> netIssuedLots(UUID woId);

    /**
     * How many outputs into this lot and issues to its work orders there have been. It only grows, so a check that
     * remembers it is out of date exactly when something it did not see has happened, whatever any clock says.
     */
    long lineState(UUID lotId);
}
