package com.pms.wo;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record WeightRequest(@NotNull @DecimalMin("0.0001") BigDecimal weightKg, @NotNull Instant measuredAt) { }

record WeightResponse(UUID readingId, UUID woId, int operationSeq, Instant measuredAt, BigDecimal weightKg) { }

record MoistureCheckRequest(@NotNull Instant deviceTime) { }

record StepCheckResponse(UUID id, UUID woId, int operationSeq, String ruleCode, UUID traceId, String flagCodes,
                         java.util.Map<String, Object> metrics) {
    static StepCheckResponse of(StepReadingStore.StepCheck c) {
        return new StepCheckResponse(c.id(), c.woId(), c.seq(), c.ruleCode(), c.traceId(), c.flagCodes(), c.metrics());
    }
}
