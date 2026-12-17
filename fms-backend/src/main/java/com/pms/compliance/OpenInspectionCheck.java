package com.pms.compliance;

import java.util.UUID;

/** Port: does this lot still have an OPEN incoming quality inspection? */
interface OpenInspectionCheck {
    boolean hasOpenInspection(UUID lotId);
}
