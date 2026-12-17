package com.pms.engine.rules;

import com.pms.engine.core.Flag;
import com.pms.engine.core.RuleParams;
import com.pms.engine.core.RuleResult;
import com.pms.engine.core.Severity;
import com.pms.engine.core.TimeSeriesRule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Cold-storage decay: each interval uses real hours x q10^((T - ref)/10); sum is deducted from shelf life. */
public class Q10ShelfLifeRule implements TimeSeriesRule<Q10Input> {

    @Override
    public String code() {
        return "Q10_SHELF_LIFE";
    }

    @Override
    public RuleResult evaluate(Q10Input in, Map<String, Object> params) {
        double q10 = RuleParams.number(params, "q10").doubleValue();
        BigDecimal ref = RuleParams.number(params, "refTempC");
        BigDecimal low = RuleParams.number(params, "lowHours");
        if (q10 <= 0) throw new IllegalArgumentException("profile param 'q10' must be > 0");
        if (low.signum() < 0) throw new IllegalArgumentException("profile param 'lowHours' must be >= 0");
        if (in.remainingHours() == null || in.remainingHours().signum() < 0) {
            throw new IllegalArgumentException("remainingHours is required and must be >= 0");
        }
        List<TempReading> readings = in.readings() == null ? List.of() : in.readings();

        for (TempReading r : readings) {
            if (r == null || r.at() == null || r.tempC() == null) {
                throw new IllegalArgumentException("every reading needs a time and a temperature");
            }
        }

        double consumed = 0;
        boolean warm = false;
        List<String> steps = new ArrayList<>();
        for (int i = 0; i + 1 < readings.size(); i++) {
            TempReading a = readings.get(i);
            TempReading b = readings.get(i + 1);
            if (b.at().isBefore(a.at())) throw new IllegalArgumentException("readings must be in time order");
            double hours = Duration.between(a.at(), b.at()).toSeconds() / 3600.0;
            double multiplier = Math.pow(q10, a.tempC().subtract(ref).doubleValue() / 10.0);
            if (a.tempC().compareTo(ref) > 0) warm = true;
            consumed += hours * multiplier;
            steps.add("interval " + a.at() + " -> " + b.at() + ": " + hours + " h x " + multiplier
                    + " (q10^((" + a.tempC() + " - " + ref + ")/10))");
        }
        BigDecimal consumedHours = BigDecimal.valueOf(consumed).setScale(2, RoundingMode.HALF_UP);
        BigDecimal remaining = in.remainingHours().subtract(consumedHours).setScale(2, RoundingMode.HALF_UP);

        List<Flag> flags = new ArrayList<>();
        if (warm) flags.add(new Flag("THERMAL_EXCURSION_MINOR", Severity.WARN));
        if (remaining.signum() <= 0) {
            flags.add(new Flag("SHELF_LIFE_EXPIRED", Severity.BLOCK));
        } else if (remaining.compareTo(low) < 0) {
            flags.add(new Flag("SHELF_LIFE_LOW", Severity.WARN));
        }
        return new RuleResult(Map.of("consumedHours", consumedHours, "remainingHours", remaining), flags, steps);
    }
}
