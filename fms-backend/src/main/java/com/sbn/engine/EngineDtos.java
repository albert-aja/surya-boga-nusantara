package com.sbn.engine;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

record AqlRunRequest(
        @NotNull UUID factoryId,
        @NotNull UUID profileId,
        @NotNull UUID subjectId,
        @Min(1) int sampleSize,
        @Min(0) int defectiveUnits,
        @NotNull Instant deviceTime) { }

record AqlRunResponse(UUID traceId, Map<String, Object> metrics, List<Map<String, Object>> flags) { }
