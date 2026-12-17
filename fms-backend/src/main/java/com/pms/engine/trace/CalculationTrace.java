package com.pms.engine.trace;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One immutable record of a rule run. JSON columns hold inputs, formula steps, metrics and flags. */
@Getter
@Setter
public class CalculationTrace {
    private UUID id;
    private UUID factoryId;
    private String ruleCode;
    private UUID profileId;
    private int profileVersion;
    private String subjectType;
    private UUID subjectId;
    private String inputsJson;
    private String stepsJson;
    private String metricsJson;
    private String flagsJson;
    private BigDecimal costImpact;
    private String costCurrency;
    private Instant deviceTime;
    private Instant serverReceivedAt;
    private UUID createdBy;
}
