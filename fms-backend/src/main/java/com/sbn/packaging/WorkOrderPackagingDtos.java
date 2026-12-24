package com.sbn.packaging;

import java.util.List;
import java.util.UUID;

record Pin(UUID specId, int versionNo, String market, UUID plantFactoryId, String plantCode, String versionStatus, boolean sample) { }

/** {@code kind} is null when no packaging spec concerns the work order's item. */
record WorkOrderPackaging(String kind, List<String> markets, Pin pin, String problem) { }
