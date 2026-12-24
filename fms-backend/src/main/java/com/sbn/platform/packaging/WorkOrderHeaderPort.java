package com.sbn.platform.packaging;

import java.util.Optional;
import java.util.UUID;

/** Platform seam: packaging reads the few work-order facts it needs. */
public interface WorkOrderHeaderPort {

    record Header(UUID factoryId, UUID itemId, String status) { }

    Optional<Header> find(UUID woId);
}
