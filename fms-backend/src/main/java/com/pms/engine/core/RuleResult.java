package com.pms.engine.core;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Output of a rule: derived metrics, raised flags, and the readable formula steps. */
public record RuleResult(Map<String, BigDecimal> metrics, List<Flag> flags, List<String> steps) {
    public RuleResult {
        metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
        flags = flags == null ? List.of() : List.copyOf(flags);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }
}
