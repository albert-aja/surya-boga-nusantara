package com.pms.wo;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Storage port for weight readings and engine step checks (append-only). */
interface StepReadingStore {

    record WeightRow(Instant at, BigDecimal kg) { }

    record StepCheck(UUID id, UUID woId, int seq, String ruleCode, UUID traceId, String flagCodes) { }

    void insertWeight(UUID woId, int seq, Instant at, BigDecimal kg, UUID by);

    /** Readings of one operation, oldest first. */
    List<WeightRow> weights(UUID woId, int seq);

    void insertCheck(StepCheck check);

    List<StepCheck> checks(UUID woId, int seq);
}
