package com.pms.engine.rules;

import java.util.List;

/** Product temperature over time during a heat step (pasteurization, retort). */
public record ThermalInput(List<TempReading> readings) { }
