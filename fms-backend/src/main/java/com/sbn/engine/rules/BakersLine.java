package com.sbn.engine.rules;

import java.math.BigDecimal;

/** One ingredient as a percentage of the base ingredient (the base itself is 100% and is not listed). */
public record BakersLine(String key, BigDecimal percent) { }
