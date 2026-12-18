package com.pms.coldchain;

import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.ConflictException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records warehouse temperature readings. */
@Service
class ReadingService {

    static final BigDecimal MIN_TEMP = new BigDecimal("-80");
    static final BigDecimal MAX_TEMP = new BigDecimal("60");
    static final Duration MAX_CLOCK_DRIFT = Duration.ofMinutes(5);
    static final int MAX_ROWS = 1000;

    private final ReadingStore store;
    private final Clock clock;

    ReadingService(ReadingStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Transactional
    ZoneReading add(UUID warehouseId, Instant at, BigDecimal tempC, UUID by) {
        if (warehouseId == null || at == null || tempC == null) {
            throw new BusinessRuleException("READING_INVALID", "A reading needs a warehouse, a time and a temperature");
        }
        if (tempC.compareTo(MIN_TEMP) < 0 || tempC.compareTo(MAX_TEMP) > 0) {
            throw new BusinessRuleException("TEMP_OUT_OF_RANGE", "Temperature must be between -80 and 60 degrees C");
        }
        if (at.isAfter(Instant.now(clock).plus(MAX_CLOCK_DRIFT))) {
            throw new BusinessRuleException("READING_IN_FUTURE", "The reading time is in the future; check the device clock");
        }
        if (store.exists(warehouseId, at)) {
            throw new ConflictException("DUPLICATE_READING", "A reading for this warehouse at " + at + " already exists");
        }
        UUID id = store.insert(warehouseId, at, tempC, "MANUAL", by);
        return new ZoneReading(id, warehouseId, at, tempC);
    }

    record ReadingList(List<ZoneReading> readings, boolean truncated) { }

    @Transactional(readOnly = true)
    ReadingList list(UUID warehouseId, Instant from, Instant to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new BusinessRuleException("READING_RANGE_INVALID", "from must not be after to");
        }
        List<ZoneReading> rows = store.newest(warehouseId, from, to, MAX_ROWS + 1);
        boolean truncated = rows.size() > MAX_ROWS;
        return new ReadingList(truncated ? rows.subList(rows.size() - MAX_ROWS, rows.size()) : rows, truncated);
    }
}
