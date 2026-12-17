package com.pms.engine.rules;

import java.math.BigDecimal;
import java.util.List;

public record Q10Input(BigDecimal remainingHours, List<TempReading> readings) { }
