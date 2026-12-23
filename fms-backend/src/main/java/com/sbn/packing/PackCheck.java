package com.sbn.packing;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** One pack-out check. {@code metrics} are filled only on the result of a run (they live in the trace); stored rows carry null. */
record PackCheck(UUID id, UUID factoryId, UUID lotId, UUID itemId, String checkType, UUID traceId, String flagCodes,
                 boolean blocking, Instant createdAt, Map<String, Object> metrics) { }
