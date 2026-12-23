package com.sbn.wo;

import java.util.Optional;
import java.util.UUID;

interface WorkOrderLookup {
    Optional<WorkOrderRef> find(UUID woId);
}
