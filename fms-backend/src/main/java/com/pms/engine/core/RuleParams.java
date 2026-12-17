package com.pms.engine.core;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Small helpers for reading profile params safely. */
public final class RuleParams {
    private RuleParams() { }

    public static BigDecimal number(Map<String, Object> params, String key) {
        Object v = params == null ? null : params.get(key);
        if (!(v instanceof Number n)) {
            throw new IllegalArgumentException("profile param '" + key + "' is required and must be a number");
        }
        return new BigDecimal(n.toString());
    }

    public static List<?> list(Map<String, Object> params, String key) {
        Object v = params == null ? null : params.get(key);
        if (v == null) return List.of();
        if (!(v instanceof List<?> l)) {
            throw new IllegalArgumentException("profile param '" + key + "' must be a list");
        }
        return l;
    }
}
