package com.sbn.qc;

import java.util.UUID;

/** One engine-backed check on an incoming inspection. {@code blocking} means a PASS needs QC_OVERRIDE. */
record InspectionCheck(UUID id, UUID inspectionId, String ruleCode, UUID traceId, String flagCodes, boolean blocking) { }
