package com.sbn.wo;

import java.util.Set;
import java.util.UUID;

/** The few work-order facts process readings need. */
record WorkOrderRef(UUID id, UUID factoryId, UUID itemId, String status, Set<Integer> operationSeqs) { }
