package com.pms.engine.rules;

import java.math.BigDecimal;

/** One freezing run: product thickness (m), freezer air temperature, the hours it actually took, and the final core temperature. */
public record FreezingInput(BigDecimal thicknessM, BigDecimal airTempC, BigDecimal actualHours, BigDecimal finalCoreTempC) { }
