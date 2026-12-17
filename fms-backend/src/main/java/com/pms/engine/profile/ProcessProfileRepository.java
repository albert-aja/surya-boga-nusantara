package com.pms.engine.profile;

import java.util.Optional;
import java.util.UUID;

public interface ProcessProfileRepository {
    Optional<ProcessProfile> findById(UUID id);

    /** Highest version for (factory, rule, item); 0 when none. {@code itemId} may be null. */
    int maxVersion(UUID factoryId, String ruleCode, UUID itemId);

    void insert(ProcessProfile profile);

    void updateStatus(UUID id, ProfileStatus status);
}
