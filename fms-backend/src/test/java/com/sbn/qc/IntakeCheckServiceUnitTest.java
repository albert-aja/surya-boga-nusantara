package com.sbn.qc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.RuleRunner;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.profile.ProfileTestSupport;
import com.sbn.engine.rules.AqlInput;
import com.sbn.engine.rules.WaterActivityInput;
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

class IntakeCheckServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T03:00:00Z"), ZoneOffset.UTC);
    private static final UUID FACTORY = UUID.randomUUID(), ITEM = UUID.randomUUID(), LOT = UUID.randomUUID(), INSPECTION = UUID.randomUUID();

    static class MemChecks implements IntakeCheckStore {
        final List<InspectionCheck> rows = new ArrayList<>();
        public void insert(InspectionCheck c) { rows.add(c); }
        public List<InspectionCheck> list(UUID inspectionId) { return rows.stream().filter(c -> c.inspectionId().equals(inspectionId)).toList(); }
        public boolean hasBlocking(UUID inspectionId) { return rows.stream().anyMatch(c -> c.inspectionId().equals(inspectionId) && c.blocking()); }
    }

    private final MemChecks checks = new MemChecks();
    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, JsonMapper.builder().build());
    private String status = "OPEN";
    private final InspectionLookup lookup = id -> id.equals(INSPECTION)
            ? Optional.of(new InspectionRef(INSPECTION, FACTORY, ITEM, LOT, UUID.randomUUID(), status)) : Optional.empty();
    private final IntakeCheckService service = new IntakeCheckService(lookup, checks, profiles, runner, JsonMapper.builder().build(), CLOCK);
    private final IntakeCheckGuard guard = new IntakeCheckGuard(checks);
    private static final Instant DEVICE = Instant.parse("2026-12-17T02:55:00Z");

    private void profile(String rule, Map<String, Object> params) {
        ProcessProfile p = profiles.create(FACTORY, rule, null, LocalDate.of(2026, 1, 1), params);
        ProfileTestSupport.activate(profiles, p.getId());
    }

    @BeforeEach
    void profiles() {
        profile("AQL_SAMPLING", Map.of("acceptMaxDefectPct", 2.0, "conditionalMaxDefectPct", 4.0));
        profile("WATER_ACTIVITY", Map.of("shelfStableBelow", 0.60, "moldRiskMax", 0.85));
    }

    @Test
    void failedAqlStoresABlockingCheckWithTrace() {
        InspectionCheck c = service.runAql(INSPECTION, new AqlInput(50, 3), DEVICE);
        assertThat(c.blocking()).isTrue();
        assertThat(c.flagCodes()).isEqualTo("LOT_REJECTED_RETURN");
        assertThat(traces).hasSize(1);
        assertThat(c.traceId()).isEqualTo(traces.get(0).getId());
        assertThat(traces.get(0).getSubjectType()).isEqualTo("LOT");
    }

    @Test
    void acceptedAqlIsNotBlocking() {
        assertThat(service.runAql(INSPECTION, new AqlInput(50, 1), DEVICE).blocking()).isFalse();
    }

    @Test
    void highWaterActivityBlocksAndLowDoesNot() {
        assertThat(service.runWaterActivity(INSPECTION, new WaterActivityInput(new BigDecimal("0.9"), null), DEVICE).blocking()).isTrue();
        assertThat(service.runWaterActivity(INSPECTION, new WaterActivityInput(new BigDecimal("0.4"), null), DEVICE).blocking()).isFalse();
    }

    @Test
    void completedInspectionRejectsNewChecks() {
        status = "PASSED";
        assertThatThrownBy(() -> service.runAql(INSPECTION, new AqlInput(50, 1), DEVICE)).isInstanceOf(ConflictException.class);
    }

    @Test
    void unknownInspectionIsNotFound() {
        assertThatThrownBy(() -> service.runAql(UUID.randomUUID(), new AqlInput(50, 1), DEVICE)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void missingProfileIsABusinessRuleError() {
        repo.rows.clear();
        assertThatThrownBy(() -> service.runAql(INSPECTION, new AqlInput(50, 1), DEVICE))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("PROFILE_MISSING");
    }

    @Test
    void invalidInputBecomesBusinessRuleError() {
        assertThatThrownBy(() -> service.runAql(INSPECTION, new AqlInput(0, 0), DEVICE))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("RULE_INPUT_INVALID");
    }

    @Test
    void guardBlocksPassWithoutOverrideAndAllowsOtherCases() {
        assertThat(guard.canComplete(INSPECTION, "PASSED", false)).isTrue();   // no checks yet: unchanged behavior
        service.runAql(INSPECTION, new AqlInput(50, 3), DEVICE);
        assertThat(guard.canComplete(INSPECTION, "PASSED", false)).isFalse();
        assertThat(guard.canComplete(INSPECTION, "CONDITIONAL", false)).isFalse();
        assertThat(guard.canComplete(INSPECTION, "PASSED", true)).isTrue();
        assertThat(guard.canComplete(INSPECTION, "FAILED", false)).isTrue();
    }
}
