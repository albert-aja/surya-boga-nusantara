package com.pms.engine.rules;

import java.math.BigDecimal;

/** {@code moisturePct} may be null when only a_w was measured. */
public record WaterActivityInput(BigDecimal aw, BigDecimal moisturePct) { }
