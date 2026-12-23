package com.sbn.engine.rules;

import java.util.List;

/** Shared checks for ordered temperature readings. */
final class Readings {

    private Readings() { }

    /** Non-empty, no nulls, every temperature present, strictly increasing times. */
    static List<TempReading> validated(List<TempReading> readings) {
        if (readings == null || readings.isEmpty()) throw new IllegalArgumentException("at least one reading is required");
        for (int i = 0; i < readings.size(); i++) {
            TempReading r = readings.get(i);
            if (r == null || r.at() == null || r.tempC() == null) throw new IllegalArgumentException("every reading needs a time and a temperature");
            if (i > 0 && !r.at().isAfter(readings.get(i - 1).at())) {
                throw new IllegalArgumentException("readings must be in strictly increasing time order");
            }
        }
        return readings;
    }
}
