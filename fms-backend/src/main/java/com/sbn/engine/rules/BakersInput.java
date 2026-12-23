package com.sbn.engine.rules;

import java.math.BigDecimal;
import java.util.List;

/** {@code hydrationKey} names the water line to check against the hydration range; null skips that check. */
public record BakersInput(BigDecimal baseMassKg, List<BakersLine> lines, String hydrationKey) { }
