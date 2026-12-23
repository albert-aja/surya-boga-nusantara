package com.sbn.coldchain;

import com.sbn.engine.rules.TempReading;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Builds the temperature timeline a lot lived through, for the Q10 decay rule. */
final class ThermalHistory {

    private ThermalHistory() { }

    /**
     * Points from stock-in to now. The start temperature is the reading at stock-in, else {@code tempBeforeFirst}
     * (the last reading before stock-in), else {@code refTempC}. Readings after stock-in and up to now follow in time order;
     * the last known temperature carries to {@code now}. When {@code now} is not after stock-in there is a single point.
     */
    static List<TempReading> build(Instant stockedAt, Instant now, List<ZoneReading> readings, BigDecimal tempBeforeFirst, BigDecimal refTempC) {
        BigDecimal start = tempBeforeFirst != null ? tempBeforeFirst : refTempC;
        List<ZoneReading> sorted = readings.stream().sorted(Comparator.comparing(ZoneReading::measuredAt)).toList();
        for (ZoneReading r : sorted) {
            if (r.measuredAt().equals(stockedAt)) start = r.tempC();
        }
        List<TempReading> points = new ArrayList<>();
        points.add(new TempReading(stockedAt, start));
        if (!now.isAfter(stockedAt)) return points;
        BigDecimal last = start;
        for (ZoneReading r : sorted) {
            if (r.measuredAt().isAfter(stockedAt) && !r.measuredAt().isAfter(now)) {
                points.add(new TempReading(r.measuredAt(), r.tempC()));
                last = r.tempC();
            }
        }
        if (points.get(points.size() - 1).at().isBefore(now)) points.add(new TempReading(now, last));
        return points;
    }
}
