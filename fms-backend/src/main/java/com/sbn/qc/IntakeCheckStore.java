package com.sbn.qc;

import java.util.List;
import java.util.UUID;

interface IntakeCheckStore {
    void insert(InspectionCheck check);

    List<InspectionCheck> list(UUID inspectionId);

    boolean hasBlocking(UUID inspectionId);
}
