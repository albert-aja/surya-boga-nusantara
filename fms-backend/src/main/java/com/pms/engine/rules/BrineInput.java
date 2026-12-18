package com.pms.engine.rules;

import com.pms.engine.core.OptionalInput;
import java.math.BigDecimal;

/** Masses in kg; {@code productWaterMassKg} and {@code nitritePpm} may be null. */
public record BrineInput(BigDecimal saltMassKg, BigDecimal waterMassKg, @OptionalInput BigDecimal productWaterMassKg, @OptionalInput BigDecimal nitritePpm) { }
