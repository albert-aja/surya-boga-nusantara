package com.pms.engine.rules;

import java.math.BigDecimal;
import java.time.Instant;

public record TempReading(Instant at, BigDecimal tempC) { }
