package com.sbn.compliance;

import java.util.Optional;
import java.util.UUID;

interface ReleaseRuleStore {
    Optional<ReleaseRules> find(UUID itemId);

    void upsert(ReleaseRules rules);
}
