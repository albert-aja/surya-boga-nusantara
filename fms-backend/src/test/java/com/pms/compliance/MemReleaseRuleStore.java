package com.pms.compliance;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

class MemReleaseRuleStore implements ReleaseRuleStore {
    final Map<UUID, ReleaseRules> rows = new HashMap<>();

    public Optional<ReleaseRules> find(UUID itemId) { return Optional.ofNullable(rows.get(itemId)); }
    public void upsert(ReleaseRules r) { rows.put(r.itemId(), r); }
}
