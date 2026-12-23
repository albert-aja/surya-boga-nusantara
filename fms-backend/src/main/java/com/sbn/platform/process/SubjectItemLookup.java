package com.sbn.platform.process;

import java.util.Optional;
import java.util.UUID;

/** Which item a process-check subject is about. Implemented by the module that owns that kind of subject. */
public interface SubjectItemLookup {

    /** The subject type this answers for, such as LOT or WORK_ORDER. */
    String subjectType();

    Optional<UUID> itemOf(UUID subjectId);
}
