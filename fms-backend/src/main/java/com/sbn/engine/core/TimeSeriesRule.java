package com.sbn.engine.core;

/** Marker for rules that fold an ordered series of timed readings into one result (decay, F0, drift). */
public interface TimeSeriesRule<I> extends Rule<I> { }
