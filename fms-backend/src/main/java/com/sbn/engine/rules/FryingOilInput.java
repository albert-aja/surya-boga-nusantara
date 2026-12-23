package com.sbn.engine.rules;

import java.math.BigDecimal;

public record FryingOilInput(BigDecimal tpmPct, BigDecimal ffaPct, BigDecimal operatingHours, int batchCount) { }
