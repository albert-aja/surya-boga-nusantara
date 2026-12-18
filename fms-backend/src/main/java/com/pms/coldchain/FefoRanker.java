package com.pms.coldchain;

import com.pms.engine.core.RuleResult;
import com.pms.engine.rules.Q10Input;
import com.pms.engine.rules.Q10ShelfLifeRule;
import com.pms.engine.rules.TempReading;
import com.pms.inventory.StockLotQuery.LotStock;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Ranks lots for dispatch by effective remaining shelf life (Q10 thermal decay), least first. */
final class FefoRanker {

    private static final Q10ShelfLifeRule RULE = new Q10ShelfLifeRule();

    private FefoRanker() { }

    private record Unranked(LotStock lot, BigDecimal remaining, BigDecimal consumed, List<String> flags, int group) { }

    /** Hours of shelf life a lot had when it was first stocked: expiry minus first stock-in (never negative). */
    static BigDecimal startHours(LotStock lot) {
        return BigDecimal.valueOf(Duration.between(lot.firstStockInAt(), lot.expiresAt()).toSeconds())
                .divide(BigDecimal.valueOf(3600), 2, RoundingMode.HALF_UP).max(BigDecimal.ZERO);
    }

    static List<RankedLot> rank(List<LotStock> lots, Function<LotStock, List<TempReading>> history, Map<String, Object> q10Params, Instant now) {
        List<Unranked> items = new ArrayList<>();
        for (LotStock lot : lots) {
            if (lot.expiresAt() == null) {
                items.add(new Unranked(lot, null, null, List.of(), 1));
                continue;
            }
            BigDecimal startHours = startHours(lot);
            RuleResult res = RULE.evaluate(new Q10Input(startHours, history.apply(lot)), q10Params);
            List<String> flags = new ArrayList<>(res.flags().stream().map(f -> f.code()).toList());
            BigDecimal remaining = res.metrics().get("remainingHours");
            // a cold store can stretch the Q10 life past the date printed on the pack: the label date always wins
            BigDecimal labelHours = BigDecimal.valueOf(Duration.between(now, lot.expiresAt()).toSeconds())
                    .divide(BigDecimal.valueOf(3600), 2, RoundingMode.HALF_UP).max(BigDecimal.ZERO);
            if (labelHours.compareTo(remaining) < 0) {
                remaining = labelHours;
                flags.add("LABEL_EXPIRY_FIRST");
                if (q10Params.get("lowHours") instanceof Number low && remaining.compareTo(new BigDecimal(low.toString())) < 0
                        && !flags.contains("SHELF_LIFE_LOW")) {
                    flags.add("SHELF_LIFE_LOW");
                }
            }
            boolean expired = flags.contains("SHELF_LIFE_EXPIRED");
            items.add(new Unranked(lot, remaining, res.metrics().get("consumedHours"), flags, expired ? 2 : 0));
        }
        items.sort(Comparator.comparingInt(Unranked::group)
                .thenComparing(Unranked::remaining, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(u -> u.lot().lotNo()));
        List<RankedLot> out = new ArrayList<>();
        int priority = 1;
        for (Unranked u : items) {
            out.add(new RankedLot(u.lot().lotId(), u.lot().lotNo(), u.lot().expiresAt(), u.lot().availableBase(),
                    u.remaining(), u.consumed(), u.flags(), priority++));
        }
        return out;
    }
}
