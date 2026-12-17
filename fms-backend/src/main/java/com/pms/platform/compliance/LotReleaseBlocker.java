package com.pms.platform.compliance;

import java.util.Optional;
import java.util.UUID;

/** Platform seam: inventory asks every blocker before releasing a lot to AVAILABLE. Empty means no objection. */
public interface LotReleaseBlocker {
    Optional<String> blockReason(UUID lotId);
}
