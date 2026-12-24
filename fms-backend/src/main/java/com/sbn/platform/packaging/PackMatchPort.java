package com.sbn.platform.packaging;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Platform seam: what the packaging line of a finished lot should carry, and what is on it. */
public interface PackMatchPort {

    record Art(UUID specId, UUID specVersionId, int versionNo, String brand, String flavorCode, UUID itemId, String itemCode,
               String market, String plantCode, boolean sample) { }

    /** A packaging lot on the line; {@code art} is null when none is recorded for it. */
    record Roll(UUID lotId, String lotNo, Art art, boolean issued) { }

    record Facts(List<Art> expected, List<Roll> loaded) { }

    /** Does this finished lot need a packaging match before it can be released? */
    boolean required(UUID lotId);

    /** The same question for output about to be booked by a work order. */
    boolean requiredAtOutput(UUID itemId, UUID woId);

    /** The scanned rolls plus every printed roll still issued to the lot's packing orders. */
    Facts facts(UUID lotId, List<UUID> scannedIds, List<String> scannedNos);

    /** The newest output into the lot or issue to its orders: a match older than this is out of date. */
    Optional<Instant> lastLineChange(UUID lotId);
}
