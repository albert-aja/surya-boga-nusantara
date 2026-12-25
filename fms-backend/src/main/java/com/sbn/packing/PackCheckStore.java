package com.sbn.packing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface PackCheckStore {
    void insert(PackCheck check, UUID by);

    List<PackCheck> forLot(UUID lotId);

    /** Who recorded this check. */
    Optional<UUID> recordedBy(UUID checkId);

    /** The newest check of this type for the lot. */
    Optional<PackCheck> latest(UUID lotId, String checkType);

    /** Remembers how much had happened on the line when this check was made. */
    void sawLine(UUID checkId, long lineState);

    /** Has anything happened on the line since? A check that remembers nothing is out of date. */
    boolean outOfDate(UUID checkId, long lineState);
}
