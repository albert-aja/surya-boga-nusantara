package com.pms.coldchain;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record ReadingRequest(@NotNull UUID factoryId, @NotNull Instant measuredAt, @NotNull BigDecimal tempC) { }

record ReadingResponse(UUID id, UUID warehouseId, Instant measuredAt, BigDecimal tempC) {
    static ReadingResponse of(ZoneReading r) {
        return new ReadingResponse(r.id(), r.warehouseId(), r.measuredAt(), r.tempC());
    }
}

record AssessmentRequest(@NotNull UUID factoryId, @NotNull UUID warehouseId, @NotNull Instant deviceTime) { }

record ReadingListResponse(java.util.List<ReadingResponse> readings, boolean truncated) { }
