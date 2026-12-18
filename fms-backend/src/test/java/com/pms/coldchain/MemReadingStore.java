package com.pms.coldchain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

class MemReadingStore implements ReadingStore {
    final List<ZoneReading> rows = new ArrayList<>();

    public boolean exists(UUID warehouseId, Instant at) {
        return rows.stream().anyMatch(r -> r.warehouseId().equals(warehouseId) && r.measuredAt().equals(at));
    }
    public UUID insert(UUID warehouseId, Instant at, BigDecimal tempC, String source, UUID by) {
        UUID id = UUID.randomUUID();
        rows.add(new ZoneReading(id, warehouseId, at, tempC));
        return id;
    }
    public List<ZoneReading> between(UUID warehouseId, Instant from, Instant to) {
        betweenCalls++;
        return rows.stream().filter(r -> r.warehouseId().equals(warehouseId) && !r.measuredAt().isBefore(from) && !r.measuredAt().isAfter(to))
                .sorted(Comparator.comparing(ZoneReading::measuredAt)).toList();
    }
    int betweenCalls = 0, latestCalls = 0;
    public List<ZoneReading> newest(UUID warehouseId, Instant from, Instant to, int limit) {
        List<ZoneReading> all = between(warehouseId, from, to);
        return all.size() <= limit ? all : all.subList(all.size() - limit, all.size());
    }
    public Optional<ZoneReading> latestAtOrBefore(UUID warehouseId, Instant at) {
        latestCalls++;
        return rows.stream().filter(r -> r.warehouseId().equals(warehouseId) && !r.measuredAt().isAfter(at))
                .max(Comparator.comparing(ZoneReading::measuredAt));
    }
}
