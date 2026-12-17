package com.pms.engine.rules;

import java.util.List;

/** Weights of one batch over time; the first point is the initial weight. */
public record MoistureInput(List<WeightPoint> points) { }
