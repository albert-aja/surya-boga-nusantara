package com.sbn.coldchain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage port for warehouse temperature readings (append-only). */
interface ReadingStore {
    boolean exists(UUID warehouseId, Instant at);

    UUID insert(UUID warehouseId, Instant at, BigDecimal tempC, String source, UUID by);

    /** Readings with {@code from <= measuredAt <= to}, oldest first. */
    List<ZoneReading> between(UUID warehouseId, Instant from, Instant to);

    /** The newest {@code limit} readings within the range, returned oldest first. */
    List<ZoneReading> newest(UUID warehouseId, Instant from, Instant to, int limit);

    Optional<ZoneReading> latestAtOrBefore(UUID warehouseId, Instant at);
}
