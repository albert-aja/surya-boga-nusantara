package com.pms.engine.profile;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProcessProfileRepository {
    Optional<ProcessProfile> findById(UUID id);

    /** Highest version for (factory, rule, item); 0 when none. {@code itemId} may be null. */
    int maxVersion(UUID factoryId, String ruleCode, UUID itemId);

    /** ACTIVE profiles effective on {@code onDate} for the rule, either for this item or factory-wide (item null). */
    List<ProcessProfile> findActive(UUID factoryId, String ruleCode, UUID itemId, LocalDate onDate);

    /** All profiles of a factory, newest first; {@code ruleCode} may be null for every rule. */
    List<ProcessProfile> list(UUID factoryId, String ruleCode);

    void insert(ProcessProfile profile);

    void updateStatus(UUID id, ProfileStatus status);
}
