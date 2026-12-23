package com.sbn.wo;

import java.math.BigDecimal;
import java.util.UUID;

/** One material requirement line of a work order. */
record Requirement(UUID itemId, String itemCode, BigDecimal qty, String uom) { }
