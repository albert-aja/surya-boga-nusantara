package com.pms.platform.compliance;

import java.util.UUID;

/** Platform seam: work-order output asks which initial status a new finished-goods lot of this item must get. */
public interface OutputReleaseGate {

    /** "QUARANTINE" when the item needs QA release before stock is usable; otherwise "AVAILABLE". */
    String initialLotStatus(UUID itemId);
}
