package com.pms.compliance;

import java.util.UUID;

/** Release rules of one item: BPOM metadata needed before release, and whether QA must release output lots. */
record ReleaseRules(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String bpomRegNo, String batchCodePattern) { }
