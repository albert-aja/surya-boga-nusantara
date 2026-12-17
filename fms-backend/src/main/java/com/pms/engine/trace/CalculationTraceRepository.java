package com.pms.engine.trace;

/** Append-only store: there is deliberately no update or delete. */
public interface CalculationTraceRepository {
    void insert(CalculationTrace trace);
}
