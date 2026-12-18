package com.pms.packing;

import java.util.Set;
import java.util.UUID;

/** A lot as packing sees it; {@code factoryIds} are the factories that actually hold stock of it. */
record LotRef(UUID lotId, UUID itemId, String status, Set<UUID> factoryIds) { }
