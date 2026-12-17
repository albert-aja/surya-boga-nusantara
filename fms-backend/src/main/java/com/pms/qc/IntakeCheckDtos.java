package com.pms.qc;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record AqlCheckRequest(@Min(1) int sampleSize, @Min(0) int defectiveUnits, @NotNull Instant deviceTime) { }

record WaterActivityCheckRequest(@NotNull BigDecimal aw, BigDecimal moisturePct, @NotNull Instant deviceTime) { }

record CheckResponse(UUID id, UUID inspectionId, String ruleCode, UUID traceId, String flagCodes, boolean blocking) {
    static CheckResponse of(InspectionCheck c) {
        return new CheckResponse(c.id(), c.inspectionId(), c.ruleCode(), c.traceId(), c.flagCodes(), c.blocking());
    }
}
