package com.pms.platform.compliance;

import java.util.List;
import java.util.UUID;

/** Result of the receiving compliance check. {@code blocked} means the lot must not be released. */
public record ComplianceDecision(boolean blocked, List<String> flagCodes, UUID traceId) {
    public ComplianceDecision {
        flagCodes = flagCodes == null ? List.of() : List.copyOf(flagCodes);
    }

    public static ComplianceDecision ok() {
        return new ComplianceDecision(false, List.of(), null);
    }
}
