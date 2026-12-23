package com.sbn.engine.rules;

import java.math.BigDecimal;

/** One CIP stage as measured: WASH, RINSE or SANITIZE, with duration (min), mean temperature, concentration (%), and flow (L/min). */
public record CipStep(String stage, BigDecimal durationMin, BigDecimal avgTempC, BigDecimal concentrationPct, BigDecimal flowLpm) { }
