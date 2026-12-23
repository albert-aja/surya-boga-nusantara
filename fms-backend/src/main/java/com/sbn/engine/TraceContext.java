package com.sbn.engine;

import java.math.BigDecimal;
import java.util.UUID;

/** Who and what a rule run is about, plus the money it cost (null when none). */
public record TraceContext(UUID factoryId, String subjectType, UUID subjectId,
                           BigDecimal costImpact, String costCurrency) { }
