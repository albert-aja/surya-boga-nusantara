package com.pms.engine.rules;

import java.math.BigDecimal;
import java.util.List;

/** Sample weights in grams from the filler; {@code unitsInLot} (optional) scales giveaway to kilograms. */
public record NetWeightInput(List<BigDecimal> sampleWeightsG, BigDecimal unitsInLot) { }
