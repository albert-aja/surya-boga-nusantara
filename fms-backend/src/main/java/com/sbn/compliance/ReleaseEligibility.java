package com.sbn.compliance;

import java.util.UUID;

/** Port: may the lot be moved to AVAILABLE once its Halal hold is overridden? (False when QC or another control still holds it.) */
interface ReleaseEligibility {
    boolean canRelease(UUID lotId);
}
