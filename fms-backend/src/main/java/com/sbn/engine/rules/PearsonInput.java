package com.sbn.engine.rules;

import java.math.BigDecimal;

/** Two streams (low and high concentration, %), the target concentration (%), and the batch mass (kg). */
public record PearsonInput(BigDecimal lowPct, BigDecimal highPct, BigDecimal targetPct, BigDecimal batchMassKg) { }
