package com.sbn.compliance;

import java.time.Instant;
import java.util.UUID;

record LotHold(UUID id, UUID factoryId, UUID lotId, UUID receiptLineId, String flagCodes, UUID traceId,
               String status, String overrideReason, UUID overriddenBy, Instant overriddenAt, UUID overrideRequestedBy) { }
