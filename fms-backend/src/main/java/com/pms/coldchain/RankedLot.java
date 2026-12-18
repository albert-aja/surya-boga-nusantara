package com.pms.coldchain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A lot in FEFO order. {@code remainingHours} is null for a lot without an expiry date. */
record RankedLot(UUID lotId, String lotNo, Instant expiresAt, BigDecimal availableBase, BigDecimal remainingHours,
                 BigDecimal consumedHours, List<String> flagCodes, int priority) { }
