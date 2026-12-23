package com.sbn.coldchain;

import com.sbn.engine.RuleRunner;
import com.sbn.engine.TraceContext;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.rules.Q10Input;
import com.sbn.engine.rules.Q10ShelfLifeRule;
import com.sbn.engine.rules.TempReading;
import com.sbn.engine.trace.CalculationTrace;
import com.sbn.inventory.LotQuery;
import com.sbn.inventory.StockLotQuery;
import com.sbn.inventory.StockLotQuery.LotStock;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Shelf-life decay of lots in a warehouse from its temperature readings: FEFO ranking and a traced assessment. */
@Service
class LotShelfLifeService {

    static final String RULE_CODE = "Q10_SHELF_LIFE";

    record FefoResult(List<RankedLot> lots, List<String> warehouseFlags) { }

    record Assessment(UUID traceId, BigDecimal remainingHours, BigDecimal consumedHours, List<String> flagCodes) { }

    private final ReadingStore readings;
    private final StockLotQuery stock;
    private final LotQuery lotQuery;
    private final ProcessProfileService profiles;
    private final RuleRunner runner;
    private final JsonMapper json;
    private final Clock clock;
    private final Q10ShelfLifeRule rule = new Q10ShelfLifeRule();

    LotShelfLifeService(ReadingStore readings, StockLotQuery stock, LotQuery lotQuery, ProcessProfileService profiles,
                        RuleRunner runner, JsonMapper json, Clock clock) {
        this.readings = readings;
        this.stock = stock;
        this.lotQuery = lotQuery;
        this.profiles = profiles;
        this.runner = runner;
        this.json = json;
        this.clock = clock;
    }

    /** Lots of the item in the warehouse by effective remaining life. Advisory: no trace is written. */
    @Transactional(readOnly = true)
    FefoResult fefo(UUID factoryId, UUID warehouseId, UUID itemId) {
        Instant now = Instant.now(clock);
        ProcessProfile profile = profile(factoryId, itemId, now);
        Map<String, Object> params = profile.getParams();
        List<LotStock> lots = stock.availableLots(factoryId, warehouseId, itemId);
        Instant earliest = lots.stream().map(LotStock::firstStockInAt).min(Instant::compareTo).orElse(now);
        List<ZoneReading> window = lots.isEmpty() ? List.of() : readings.between(warehouseId, earliest, now);
        BigDecimal tempBeforeEarliest = lots.isEmpty() ? null : readings.latestAtOrBefore(warehouseId, earliest).map(ZoneReading::tempC).orElse(null);
        List<RankedLot> ranked = FefoRanker.rank(lots,
                lot -> historyFrom(lot, window, tempBeforeEarliest, params, now), params, now);
        List<String> flags = new ArrayList<>();
        if (params.get("staleAfterMinutes") instanceof Number minutes) {
            Instant newest = readings.latestAtOrBefore(warehouseId, now).map(ZoneReading::measuredAt).orElse(null);
            if (newest == null || Duration.between(newest, now).compareTo(Duration.ofMinutes(minutes.longValue())) > 0) {
                flags.add("TELEMETRY_STALE");
            }
        }
        return new FefoResult(ranked, flags);
    }

    @Transactional
    Assessment assess(UUID factoryId, UUID warehouseId, UUID lotId, Instant deviceTime, UUID by) {
        LotQuery.LotInfo info = lotQuery.find(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        if (info.expiresAt() == null) {
            throw new BusinessRuleException("LOT_HAS_NO_EXPIRY", "The lot has no expiry date, so its shelf life cannot be assessed");
        }
        LotStock lot = stock.availableLots(factoryId, warehouseId, info.itemId()).stream()
                .filter(l -> l.lotId().equals(lotId)).findFirst()
                .orElseThrow(() -> new NotFoundException("Lot not found in this warehouse"));
        Instant now = Instant.now(clock);
        ProcessProfile profile = profile(factoryId, info.itemId(), now);
        CalculationTrace trace;
        try {
            trace = runner.run(rule, profile.getId(), new Q10Input(FefoRanker.startHours(lot), history(warehouseId, lot, profile.getParams(), now)),
                    deviceTime, new TraceContext(factoryId, "LOT", lotId, null, null));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("RULE_INPUT_INVALID", e.getMessage());
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> metrics = json.readValue(trace.getMetricsJson(), Map.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flags = json.readValue(trace.getFlagsJson(), List.class);
        List<String> codes = new ArrayList<>();
        for (Map<String, Object> f : flags) codes.add(String.valueOf(f.get("code")));
        return new Assessment(trace.getId(), new BigDecimal(String.valueOf(metrics.get("remainingHours"))),
                new BigDecimal(String.valueOf(metrics.get("consumedHours"))), codes);
    }

    private ProcessProfile profile(UUID factoryId, UUID itemId, Instant now) {
        try {
            return profiles.getFor(factoryId, RULE_CODE, itemId, LocalDate.ofInstant(now, ZoneOffset.UTC));
        } catch (IllegalStateException e) {
            throw new BusinessRuleException("PROFILE_MISSING", e.getMessage());
        }
    }

    /** Slices one shared reading window for a lot, so FEFO makes a constant number of queries however many lots there are. */
    private List<TempReading> historyFrom(LotStock lot, List<ZoneReading> window, BigDecimal tempBeforeWindow, Map<String, Object> params, Instant now) {
        BigDecimal ref = new BigDecimal(String.valueOf(params.get("refTempC")));
        BigDecimal before = tempBeforeWindow;
        List<ZoneReading> mine = new ArrayList<>();
        for (ZoneReading r : window) {
            if (r.measuredAt().isBefore(lot.firstStockInAt())) before = r.tempC();
            else mine.add(r);
        }
        return ThermalHistory.build(lot.firstStockInAt(), now, mine, before, ref);
    }

    private List<TempReading> history(UUID warehouseId, LotStock lot, Map<String, Object> params, Instant now) {
        BigDecimal ref = new BigDecimal(String.valueOf(params.get("refTempC")));
        BigDecimal before = readings.latestAtOrBefore(warehouseId, lot.firstStockInAt()).map(ZoneReading::tempC).orElse(null);
        return ThermalHistory.build(lot.firstStockInAt(), now, readings.between(warehouseId, lot.firstStockInAt(), now), before, ref);
    }
}
