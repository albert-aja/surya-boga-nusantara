package com.pms.qc;

import java.util.Optional;
import java.util.UUID;

/** Port: is this lot held by an active recall? */
interface RecallHoldStore {
    /** Number of an OPEN or ACTION_IN_PROGRESS recall that names the lot as a subject or holds a FOUND/QUARANTINED finding of it. */
    Optional<String> activeHoldRecallNo(UUID lotId);
}
