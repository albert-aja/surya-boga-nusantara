package com.pms.engine.rules;

import java.math.BigDecimal;

/** Masses in kg; {@code productWaterMassKg} and {@code nitritePpm} may be null. */
public record BrineInput(BigDecimal saltMassKg, BigDecimal waterMassKg, BigDecimal productWaterMassKg, BigDecimal nitritePpm) { }
