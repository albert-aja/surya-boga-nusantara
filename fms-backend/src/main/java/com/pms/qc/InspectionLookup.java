package com.pms.qc;

import java.util.Optional;
import java.util.UUID;

/** Port: find the few inspection facts the intake checks need. */
interface InspectionLookup {
    Optional<InspectionRef> find(UUID inspectionId);
}
