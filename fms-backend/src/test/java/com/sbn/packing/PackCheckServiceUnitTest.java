package com.sbn.packing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.RuleRunner;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.profile.ProfileTestSupport;
import com.sbn.engine.trace.CalculationTrace;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.ConflictException;
import com.sbn.platform.web.NotFoundException;
import com.sbn.support.InMemoryProfileRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PackCheckServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T03:00:00Z"), ZoneOffset.UTC);
    private static final UUID FACTORY = UUID.randomUUID(), ITEM = UUID.randomUUID(), LOT = UUID.randomUUID(), USER = UUID.randomUUID();

    static class MemStore implements PackCheckStore {
        private final java.util.Map<UUID, Long> seen = new java.util.HashMap<>();
        @Override public void sawLine(UUID checkId, long lineState) { seen.put(checkId, lineState); }
        @Override public boolean outOfDate(UUID checkId, long lineState) { return !Long.valueOf(lineState).equals(seen.get(checkId)); }

        final List<PackCheck> rows = new ArrayList<>();
        public void insert(PackCheck c, UUID by) { rows.add(c); recorders.put(c.id(), by); }
        final java.util.Map<UUID, UUID> recorders = new java.util.HashMap<>();
        public Optional<UUID> recordedBy(UUID checkId) { return Optional.ofNullable(recorders.get(checkId)); }
        public List<PackCheck> forLot(UUID lotId) { return rows.stream().filter(c -> c.lotId().equals(lotId)).toList(); }
        public Optional<PackCheck> latest(UUID lotId, String type) {
            return rows.stream().filter(c -> c.lotId().equals(lotId) && c.checkType().equals(type)).reduce((a, b) -> b);
        }
    }

    private String lotStatus = "QUARANTINE";
    private java.util.Set<UUID> holders = java.util.Set.of(FACTORY);
    private final MemStore store = new MemStore();
    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, JsonMapper.builder().build());
    private final LotLookup lots = id -> id.equals(LOT) ? Optional.of(new LotRef(LOT, ITEM, lotStatus, holders)) : Optional.empty();
    private final PackCheckService service = new PackCheckService(lots, store, profiles, runner, JsonMapper.builder().build(), CLOCK);
    private static final Instant DEVICE = Instant.parse("2026-12-18T02:55:00Z");

    private void profile(UUID item, String rule, Map<String, Object> params) {
        ProcessProfile p = profiles.create(FACTORY, rule, item, LocalDate.of(2026, 1, 1), params);
        ProfileTestSupport.activate(profiles, p.getId());
    }

    @BeforeEach
    void profiles() {
        profile(null, "NET_WEIGHT", Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5));
        profile(null, "MAP_GAS", Map.of("o2MaxPct", 2.0));
    }

    private static List<BigDecimal> w(String... v) {
        return java.util.Arrays.stream(v).map(BigDecimal::new).toList();
    }

    @Test
    void goodNetWeightStoresANonBlockingCheckWithTraceAndMetrics() {
        PackCheck c = service.runNetWeight(FACTORY, LOT, w("502", "503", "501", "504"), null, DEVICE, USER);
        assertThat(c.blocking()).isFalse();
        assertThat(c.checkType()).isEqualTo("NET_WEIGHT");
        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).getSubjectType()).isEqualTo("LOT");
        assertThat(c.traceId()).isEqualTo(traces.get(0).getId());
        assertThat(new BigDecimal(String.valueOf(c.metrics().get("meanG")))).isEqualByComparingTo("502.5");
        assertThat(store.rows).hasSize(1);
    }

    @Test
    void underweightBlocks() {
        PackCheck c = service.runNetWeight(FACTORY, LOT, w("495", "496", "497"), null, DEVICE, USER);
        assertThat(c.blocking()).isTrue();
        assertThat(c.flagCodes()).isEqualTo("UNDERWEIGHT_LEGAL_STOP");
    }

    @Test
    void mapOxygenBlocksAndGoodMapPasses() {
        PackCheck bad = service.runMap(FACTORY, LOT, new BigDecimal("3.0"), null, true, DEVICE, USER);
        assertThat(bad.blocking()).isTrue();
        assertThat(bad.flagCodes()).isEqualTo("HIGH_RESIDUAL_OXYGEN");
        PackCheck good = service.runMap(FACTORY, LOT, new BigDecimal("1.0"), null, true, DEVICE, USER);
        assertThat(good.blocking()).isFalse();
        assertThat(good.flagCodes()).isEmpty();
        assertThat(good.checkType()).isEqualTo("MAP");
    }

    @Test
    void onlyQuarantinedLotsAcceptChecks() {
        lotStatus = "AVAILABLE";
        assertThatThrownBy(() -> service.runNetWeight(FACTORY, LOT, w("502"), null, DEVICE, USER)).isInstanceOf(ConflictException.class);
        lotStatus = "REJECTED";
        assertThatThrownBy(() -> service.runNetWeight(FACTORY, LOT, w("502"), null, DEVICE, USER)).isInstanceOf(ConflictException.class);
        lotStatus = "EXPIRED"; // an expired lot may be re-tested, so it must be checkable
        assertThat(service.runMap(FACTORY, LOT, BigDecimal.ONE, null, true, DEVICE, USER).blocking()).isFalse();
    }

    @Test
    void unknownLotIsNotFound() {
        assertThatThrownBy(() -> service.runNetWeight(FACTORY, UUID.randomUUID(), w("502"), null, DEVICE, USER)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void missingProfileAndBadInputAreCodedBusinessErrors() {
        assertThatThrownBy(() -> service.runNetWeight(FACTORY, LOT, List.of(), null, DEVICE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("RULE_INPUT_INVALID");
        repo.rows.clear();
        assertThatThrownBy(() -> service.runNetWeight(FACTORY, LOT, w("502"), null, DEVICE, USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("PROFILE_MISSING");
    }

    @Test
    void itemSpecificProfileWinsOverFactoryWide() {
        profile(ITEM, "NET_WEIGHT", Map.of("labelWeightG", 250, "mavG", 9, "giveawayWarnG", 5, "maxT1SharePct", 2.5));
        PackCheck c = service.runNetWeight(FACTORY, LOT, w("251", "252", "253"), null, DEVICE, USER);
        assertThat(c.blocking()).isFalse();
        assertThat(new BigDecimal(String.valueOf(c.metrics().get("giveawayPerUnitG")))).isEqualByComparingTo("2");
    }

    @Test
    void claimedFactoryMustHoldTheLot() {
        UUID other = UUID.randomUUID();
        assertThatThrownBy(() -> service.runNetWeight(other, LOT, w("502"), null, DEVICE, USER)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.runMap(other, LOT, BigDecimal.ONE, null, true, DEVICE, USER)).isInstanceOf(NotFoundException.class);
        assertThat(store.rows).isEmpty();
        assertThat(traces).isEmpty();
    }

    @Test
    void lotHeldInTwoFactoriesAcceptsEitherHolder() {
        UUID other = UUID.randomUUID();
        holders = java.util.Set.of(FACTORY, other);
        profile(null, "NET_WEIGHT", Map.of("labelWeightG", 500, "mavG", 15, "giveawayWarnG", 5, "maxT1SharePct", 2.5));
        service.runNetWeight(FACTORY, LOT, w("502"), null, DEVICE, USER);
        assertThat(store.rows).hasSize(1);
    }
}
