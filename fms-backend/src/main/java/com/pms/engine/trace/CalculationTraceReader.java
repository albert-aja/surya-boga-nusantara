package com.pms.engine.trace;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read side of the append-only trace: what ran for one subject, newest first. */
public interface CalculationTraceReader {

    record TraceView(UUID id, String ruleCode, UUID profileId, int profileVersion, String subjectType, UUID subjectId,
                     String inputsJson, String metricsJson, String flagsJson, Instant deviceTime, Instant serverReceivedAt) { }

    /** Only traces of the given rule codes, newest first; {@code limit} is clamped to 1..100. */
    List<TraceView> forSubject(UUID factoryId, String subjectType, UUID subjectId, java.util.Collection<String> ruleCodes, int limit);
}
