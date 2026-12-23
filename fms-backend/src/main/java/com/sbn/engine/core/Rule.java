package com.sbn.engine.core;

import java.util.Map;

/** A pure rule: same input and profile params always give the same result. No I/O, no clock. */
public interface Rule<I> {
    String code();

    RuleResult evaluate(I input, Map<String, Object> params);
}
