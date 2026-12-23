package com.sbn.engine.profile;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Versioned, effective-dated parameters for one rule (optionally one item) in one factory. */
@Getter
@Setter
public class ProcessProfile {
    private UUID id;
    private UUID factoryId;
    private String ruleCode;
    private UUID itemId;
    private int version;
    private LocalDate effectiveFrom;
    private ProfileStatus status;
    private Map<String, Object> params;
}
