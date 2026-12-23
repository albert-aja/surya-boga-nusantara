package com.sbn.engine.core;

/** A named state raised by a rule, e.g. LOT_ACCEPTED. Names come from docs/domain. */
public record Flag(String code, Severity severity) {
    public Flag {
        if (code == null || code.isBlank()) throw new IllegalArgumentException("flag code required");
        if (severity == null) throw new IllegalArgumentException("flag severity required");
    }
}
