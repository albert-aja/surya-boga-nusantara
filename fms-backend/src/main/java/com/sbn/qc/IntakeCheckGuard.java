package com.sbn.qc;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Decides whether an inspection may be completed as PASSED/CONDITIONAL given its engine checks. */
@Component
class IntakeCheckGuard {

    private final IntakeCheckStore store;

    IntakeCheckGuard(IntakeCheckStore store) {
        this.store = store;
    }

    /** False only when the outcome releases stock (PASSED/CONDITIONAL), a blocking check exists, and no override is given. */
    @Transactional(readOnly = true)
    boolean canComplete(UUID inspectionId, String outcome, boolean hasOverride) {
        boolean releases = "PASSED".equals(outcome) || "CONDITIONAL".equals(outcome);
        return !releases || hasOverride || !store.hasBlocking(inspectionId);
    }
}
