package com.sbn.engine.rules;

import java.time.Instant;
import java.util.List;

/** Readings since the batch started, and the moment of the check. */
public record FermentInput(List<FermentReading> readings, Instant asOf) { }
