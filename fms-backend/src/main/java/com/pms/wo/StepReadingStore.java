package com.pms.wo;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Storage port for weight readings and engine step checks (append-only). */
interface StepReadingStore {

    record WeightRow(UUID id, Instant at, BigDecimal kg) { }

    /** {@code metrics} are only filled on the result of a run (they live in the trace); stored rows carry null. */
    record StepCheck(UUID id, UUID woId, int seq, String ruleCode, UUID traceId, String flagCodes,
                     java.util.Map<String, Object> metrics) { }

    /** Returns the id of the stored reading. */
    UUID insertWeight(UUID woId, int seq, Instant at, BigDecimal kg, UUID by);

    /** Readings of one operation, oldest first. */
    List<WeightRow> weights(UUID woId, int seq);

    void insertCheck(StepCheck check);

    List<StepCheck> checks(UUID woId, int seq);
}
