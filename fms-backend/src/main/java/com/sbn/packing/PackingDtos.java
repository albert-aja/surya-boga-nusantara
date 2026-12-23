package com.sbn.packing;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

record NetWeightCheckRequest(@NotNull UUID factoryId, @NotEmpty List<BigDecimal> sampleWeightsG, BigDecimal unitsInLot,
                             @NotNull Instant deviceTime) { }

record MapCheckRequest(@NotNull UUID factoryId, @NotNull BigDecimal o2Pct, BigDecimal co2Pct, Boolean sealTestPassed,
                       @NotNull Instant deviceTime) { }

record PackCheckResponse(UUID id, UUID lotId, String checkType, UUID traceId, String flagCodes, boolean blocking,
                         Instant createdAt, Map<String, Object> metrics) {
    static PackCheckResponse of(PackCheck c) {
        return new PackCheckResponse(c.id(), c.lotId(), c.checkType(), c.traceId(), c.flagCodes(), c.blocking(), c.createdAt(), c.metrics());
    }
}

record QaReleaseRequest(@NotNull UUID factoryId, String note) { }

record QaReleaseResponse(UUID lotId, UUID itemId, String status) { }
