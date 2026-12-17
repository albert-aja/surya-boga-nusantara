package com.pms.compliance;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface LotHoldStore {
    Optional<LotHold> findByLot(UUID lotId);

    void insert(LotHold hold);

    void markOverridden(UUID lotId, String reason, UUID by, Instant at);

    List<LotHold> list(UUID factoryId, String status);
}
