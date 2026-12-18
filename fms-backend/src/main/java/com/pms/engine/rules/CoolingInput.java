package com.pms.engine.rules;

import java.time.Instant;
import java.util.List;

/** Product temperature while cooling; {@code asOf} is the moment of the check (used while a stage is still open). */
public record CoolingInput(List<TempReading> readings, Instant asOf) { }
