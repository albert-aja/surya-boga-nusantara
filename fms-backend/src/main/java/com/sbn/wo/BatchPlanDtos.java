package com.sbn.wo;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

record BatchPlanRequest(@NotNull UUID baseItemId, UUID hydrationItemId, @NotNull Instant deviceTime) { }

record PlanLine(UUID itemId, String itemCode, BigDecimal massKg, BigDecimal percent) { }

record BatchPlan(UUID traceId, BigDecimal totalMassKg, int batchesNeeded, List<PlanLine> lines, List<String> flagCodes) { }
