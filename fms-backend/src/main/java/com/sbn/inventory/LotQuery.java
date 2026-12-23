package com.sbn.inventory;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The inventory module's public lot lookup for production and quality modules. They never touch inv tables. */
public interface LotQuery {

    record LotInfo(UUID id, UUID itemId, String lotNo, Instant expiresAt, String status, Instant manufacturedAt) {
        public LotInfo(UUID id, UUID itemId, String lotNo, Instant expiresAt, String status) {
            this(id, itemId, lotNo, expiresAt, status, null);
        }

        public LotInfo(UUID id, UUID itemId, String lotNo, Instant expiresAt) {
            this(id, itemId, lotNo, expiresAt, "AVAILABLE");
        }
    }

    Optional<LotInfo> find(UUID lotId);

    default Optional<LotInfo> findByItemAndNo(UUID itemId, String lotNo) {
        return Optional.empty();
    }

    /** Factories that hold this lot now or ever moved it. */
    default Set<UUID> factoriesEverHolding(UUID lotId) {
        return factoriesHolding(lotId);
    }

    /** Factories that hold stock (quantity on hand above zero) of this lot; empty for an unknown lot or a lot without stock. */
    Set<UUID> factoriesHolding(UUID lotId);
}
