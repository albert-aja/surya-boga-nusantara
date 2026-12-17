package com.pms.wo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.RuleRunner;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.profile.ProfileTestSupport;
import com.pms.engine.trace.CalculationTrace;
import com.pms.platform.web.BusinessRuleException;
import com.pms.platform.web.ConflictException;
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

class StepReadingServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T03:00:00Z"), ZoneOffset.UTC);
    private static final UUID WO = UUID.randomUUID(), FACTORY = UUID.randomUUID(), ITEM = UUID.randomUUID(), USER = UUID.randomUUID();
    private static final Instant T0 = Instant.parse("2026-12-17T01:00:00Z");

    static class MemStore implements StepReadingStore {
        final List<StepReadingStore.WeightRow> weights = new ArrayList<>();
        final List<StepReadingStore.StepCheck> checks = new ArrayList<>();
        public UUID insertWeight(UUID woId, int seq, Instant at, BigDecimal kg, UUID by) {
            UUID id = UUID.randomUUID();
            weights.add(new WeightRow(id, at, kg));
            return id;
        }
        public List<WeightRow> weights(UUID woId, int seq) { return weights; }
        public void insertCheck(StepCheck c) { checks.add(c); }
        public List<StepCheck> checks(UUID woId, int seq) { return checks; }
    }

    private String status = "IN_PROGRESS";
    private final MemStore store = new MemStore();
    private final WorkOrderLookup lookup = id -> id.equals(WO)
            ? Optional.of(new WorkOrderRef(WO, FACTORY, ITEM, status, Set.of(10, 20))) : Optional.empty();
    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, JsonMapper.builder().build());
    private final StepReadingService service = new StepReadingService(lookup, store, profiles, runner, JsonMapper.builder().build(), CLOCK);

    @BeforeEach
    void profile() {
        ProcessProfile p = profiles.create(FACTORY, "MOISTURE_CURVE", null, LocalDate.of(2026, 1, 1),
                Map.of("targetLossPct", 12, "overDryMarginPct", 3, "maxRatePctPerHour", 8));
        ProfileTestSupport.activate(profiles, p.getId());
    }

    private void w(long minutes, String kg) {
        service.addWeight(WO, 10, new BigDecimal(kg), T0.plusSeconds(minutes * 60), USER);
    }

    @Test
    void acceptsLaterAndLighterReadings() {
        w(0, "10.000");
        w(120, "8.800");
        assertThat(store.weights).hasSize(2);
    }

    @Test
    void rejectsEarlierOrEqualTimestamp() {
        w(60, "10.000");
        assertThatThrownBy(() -> w(30, "9.900")).isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("READING_OUT_OF_ORDER");
        assertThatThrownBy(() -> w(60, "9.900")).isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("READING_OUT_OF_ORDER");
    }

    @Test
    void rejectsWeightAboveTheFirstReading() {
        w(0, "10.000");
        assertThatThrownBy(() -> w(30, "10.500")).isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("WEIGHT_RISES");
    }

    @Test
    void workOrderMustBeInProgress() {
        status = "RELEASED";
        assertThatThrownBy(() -> w(0, "10.000")).isInstanceOf(ConflictException.class);
    }

    @Test
    void unknownWorkOrderOrOperationIsNotFound() {
        assertThatThrownBy(() -> service.addWeight(UUID.randomUUID(), 10, BigDecimal.ONE, T0, USER)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.addWeight(WO, 99, BigDecimal.ONE, T0, USER)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void moistureCheckStoresFlagsAndTrace() {
        w(0, "10.000");
        w(120, "8.800");
        StepReadingStore.StepCheck c = service.runMoistureCheck(WO, 10, T0.plusSeconds(7300));
        assertThat(c.flagCodes()).isEqualTo("TARGET_DRYNESS_HIT");
        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).getSubjectType()).isEqualTo("WO_OPERATION");
        assertThat(c.traceId()).isEqualTo(traces.get(0).getId());
        assertThat(store.checks).extracting(StepReadingStore.StepCheck::id).containsExactly(c.id());
    }

    @Test
    void singleReadingGivesNoFlags() {
        w(0, "10.000");
        assertThat(service.runMoistureCheck(WO, 10, T0).flagCodes()).isEmpty();
    }

    @Test
    void checkWithoutReadingsOrProfileIsRejected() {
        assertThatThrownBy(() -> service.runMoistureCheck(WO, 10, T0)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("NO_READINGS");
        w(0, "10.000");
        repo.rows.clear();
        assertThatThrownBy(() -> service.runMoistureCheck(WO, 10, T0)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("PROFILE_MISSING");
    }

    @Test
    void moistureCheckAlsoNeedsAnInProgressWorkOrder() {
        w(0, "10.000");
        status = "COMPLETED";
        assertThatThrownBy(() -> service.runMoistureCheck(WO, 10, T0)).isInstanceOf(ConflictException.class);
        assertThat(store.checks).isEmpty();
        assertThat(traces).isEmpty();
    }

    @Test
    void readingFromTheFutureIsRejected() {
        assertThatThrownBy(() -> service.addWeight(WO, 10, new BigDecimal("10.000"), Instant.now(CLOCK).plusSeconds(3600), USER))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("READING_IN_FUTURE");
        service.addWeight(WO, 10, new BigDecimal("10.000"), Instant.now(CLOCK).plusSeconds(60), USER); // small clock drift is fine
    }

    @Test
    void checkResultCarriesTheNumbersNotOnlyFlags() {
        w(0, "10.000");
        w(120, "9.000");
        StepReadingStore.StepCheck c = service.runMoistureCheck(WO, 10, T0.plusSeconds(7300));
        assertThat(c.metrics()).containsKeys("lossPct", "ratePctPerHour", "projectedMinutesToTarget");
        assertThat(new BigDecimal(String.valueOf(c.metrics().get("lossPct")))).isEqualByComparingTo("10.00");
    }

    @Test
    void addedReadingReturnsItsId() {
        assertThat(service.addWeight(WO, 10, new BigDecimal("10.000"), T0, USER).id()).isNotNull();
    }
}
