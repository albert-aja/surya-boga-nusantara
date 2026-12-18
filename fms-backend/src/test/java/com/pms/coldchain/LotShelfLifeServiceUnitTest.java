package com.pms.coldchain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.RuleRunner;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.profile.ProfileTestSupport;
import com.pms.engine.trace.CalculationTrace;
import com.pms.inventory.LotQuery;
import com.pms.inventory.StockLotQuery.LotStock;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.NotFoundException;
import com.pms.support.InMemoryProfileRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class LotShelfLifeServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final Instant T0 = NOW.minusSeconds(30 * 3600);
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID FACTORY = UUID.randomUUID(), WH = UUID.randomUUID(), ITEM = UUID.randomUUID(), USER = UUID.randomUUID();
    private static final Instant EXPIRY = T0.plusSeconds(200 * 3600);

    private final MemReadingStore readings = new MemReadingStore();
    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, JsonMapper.builder().build());
    private final LotStock lotA = new LotStock(UUID.randomUUID(), "A", T0, EXPIRY, BigDecimal.TEN, T0);
    private final LotStock lotB = new LotStock(UUID.randomUUID(), "B", T0, EXPIRY, BigDecimal.TEN, T0.plusSeconds(10 * 3600));
    private final LotStock noExpiry = new LotStock(UUID.randomUUID(), "N", T0, null, BigDecimal.TEN, T0);
    private List<LotStock> stock = List.of(lotA, lotB);
    private final LotQuery lotQuery = new LotQuery() {
        public Optional<LotInfo> find(UUID id) {
            return java.util.stream.Stream.concat(stock.stream(), java.util.stream.Stream.of(noExpiry))
                    .filter(l -> l.lotId().equals(id)).findFirst()
                    .map(l -> new LotInfo(l.lotId(), ITEM, l.lotNo(), l.expiresAt(), "AVAILABLE"));
        }
        public Set<UUID> factoriesHolding(UUID id) { return Set.of(FACTORY); }
    };
    private final LotShelfLifeService service = new LotShelfLifeService(readings, (f, w, i) -> stock, lotQuery, profiles, runner,
            JsonMapper.builder().build(), CLOCK);

    private void profile(Map<String, Object> params) {
        ProcessProfile p = profiles.create(FACTORY, "Q10_SHELF_LIFE", null, LocalDate.of(2026, 1, 1), params);
        ProfileTestSupport.activate(profiles, p.getId());
    }

    @BeforeEach
    void fixture() {
        profile(Map.of("q10", 2.0, "refTempC", 4.0, "lowHours", 24.0, "staleAfterMinutes", 30));
        readings.insert(WH, T0, new BigDecimal("14"), "MANUAL", USER);
        readings.insert(WH, NOW.minusSeconds(600), new BigDecimal("14"), "MANUAL", USER);
    }

    @Test
    void fefoRanksByEffectiveRemainingLifeFromStoredReadings() {
        LotShelfLifeService.FefoResult r = service.fefo(FACTORY, WH, ITEM);
        assertThat(r.lots()).extracting(RankedLot::lotNo).containsExactly("A", "B");
        // A: life 200h, 30h at 14C (x2) = 60 consumed -> 140 left. B: life 190h, 20h at 14C = 40 consumed -> 150 left.
        assertThat(r.lots().get(0).remainingHours()).isEqualByComparingTo("140.00");
        assertThat(r.lots().get(1).remainingHours()).isEqualByComparingTo("150.00");
        assertThat(r.warehouseFlags()).isEmpty();
        assertThat(traces).isEmpty(); // advisory read, no trace
    }

    @Test
    void missingProfileIsACodedError() {
        repo.rows.clear();
        assertThatThrownBy(() -> service.fefo(FACTORY, WH, ITEM)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("PROFILE_MISSING");
    }

    @Test
    void staleTelemetryIsFlagged() {
        readings.rows.clear();
        readings.insert(WH, NOW.minusSeconds(45 * 60), new BigDecimal("14"), "MANUAL", USER);
        assertThat(service.fefo(FACTORY, WH, ITEM).warehouseFlags()).containsExactly("TELEMETRY_STALE");
        readings.insert(WH, NOW.minusSeconds(10 * 60), new BigDecimal("14"), "MANUAL", USER);
        assertThat(service.fefo(FACTORY, WH, ITEM).warehouseFlags()).isEmpty();
    }

    @Test
    void noReadingAtAllIsStaleWhenConfigured() {
        readings.rows.clear();
        assertThat(service.fefo(FACTORY, WH, ITEM).warehouseFlags()).containsExactly("TELEMETRY_STALE");
    }

    @Test
    void noStaleFlagWhenTheParamIsAbsent() {
        repo.rows.clear();
        profile(Map.of("q10", 2.0, "refTempC", 4.0, "lowHours", 24.0));
        readings.rows.clear();
        assertThat(service.fefo(FACTORY, WH, ITEM).warehouseFlags()).isEmpty();
    }

    @Test
    void assessWritesOneTraceAndReturnsTheNumbers() {
        LotShelfLifeService.Assessment a = service.assess(FACTORY, WH, lotA.lotId(), NOW, USER);
        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).getSubjectType()).isEqualTo("LOT");
        assertThat(a.traceId()).isEqualTo(traces.get(0).getId());
        assertThat(a.remainingHours()).isEqualByComparingTo("140.00");
        assertThat(a.consumedHours()).isEqualByComparingTo("60.00");
    }

    @Test
    void assessRejectsUnknownLotLotNotInTheWarehouseAndNoExpiry() {
        assertThatThrownBy(() -> service.assess(FACTORY, WH, UUID.randomUUID(), NOW, USER)).isInstanceOf(NotFoundException.class);
        stock = List.of(lotB);
        assertThatThrownBy(() -> service.assess(FACTORY, WH, lotA.lotId(), NOW, USER)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.assess(FACTORY, WH, noExpiry.lotId(), NOW, USER)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("LOT_HAS_NO_EXPIRY");
    }

    @Test
    void fefoReadsTheReadingsOncePerCallNotOncePerLot() {
        service.fefo(FACTORY, WH, ITEM);
        assertThat(readings.betweenCalls).isEqualTo(1);
        assertThat(readings.latestCalls).isLessThanOrEqualTo(2);
    }
}
