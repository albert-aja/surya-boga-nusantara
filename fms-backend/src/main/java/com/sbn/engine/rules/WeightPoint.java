package com.sbn.engine.rules;

import java.math.BigDecimal;
import java.time.Instant;

public record WeightPoint(Instant at, BigDecimal weightKg) { }
