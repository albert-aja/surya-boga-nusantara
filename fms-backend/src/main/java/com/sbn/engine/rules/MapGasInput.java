package com.sbn.engine.rules;

import java.math.BigDecimal;

/** Residual gas in the pack headspace (percent of volume). {@code co2Pct} and {@code sealTestPassed} may be null. */
public record MapGasInput(BigDecimal o2Pct, BigDecimal co2Pct, Boolean sealTestPassed) { }
