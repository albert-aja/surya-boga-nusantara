package com.sbn.engine.rules;

import java.math.BigDecimal;
import java.time.Instant;

/** One fermentation reading: sugar (Brix), acidity (pH) and temperature (C). All fields are required. */
public record FermentReading(Instant at, BigDecimal brix, BigDecimal ph, BigDecimal tempC) { }
