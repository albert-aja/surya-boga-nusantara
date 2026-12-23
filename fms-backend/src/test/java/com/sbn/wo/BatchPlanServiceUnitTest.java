package com.sbn.wo;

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
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BatchPlanServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T03:00:00Z"), ZoneOffset.UTC);
    private static final UUID WO = UUID.randomUUID(), FACTORY = UUID.randomUUID(), WO_ITEM = UUID.randomUUID();
    private static final UUID FLOUR = UUID.randomUUID(), WATER = UUID.randomUUID(), SALT = UUID.randomUUID(), YEAST = UUID.randomUUID(), BOX = UUID.randomUUID();

    private String status = "RELEASED";
    private List<Requirement> reqs = new ArrayList<>();
    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, JsonMapper.builder().build());
    private final WorkOrderLookup lookup = id -> id.equals(WO)
            ? Optional.of(new WorkOrderRef(WO, FACTORY, WO_ITEM, status, Set.of())) : Optional.empty();
    private final MassConverter toKg = (itemId, qty, uom) -> {
        if (uom.equals("KG")) return qty;
        if (uom.equals("G")) return qty.divide(BigDecimal.valueOf(1000));
        throw new BusinessRuleException("no conversion " + uom + " to KG");
    };
    private final BatchPlanService service = new BatchPlanService(lookup, id -> reqs, toKg, profiles, runner, JsonMapper.builder().build(), CLOCK);

    private static Requirement r(UUID item, String code, String qty, String uom) {
        return new Requirement(item, code, new BigDecimal(qty), uom);
    }

    private void profile(Map<String, Object> params) {
        ProcessProfile p = profiles.create(FACTORY, "BAKERS_PERCENT", null, LocalDate.of(2026, 1, 1), params);
        ProfileTestSupport.activate(profiles, p.getId());
    }

    @BeforeEach
    void fixture() {
        reqs = new ArrayList<>(List.of(r(FLOUR, "FLOUR", "10", "KG"), r(WATER, "WATER", "6.5", "KG"),
                r(SALT, "SALT", "200", "G"), r(YEAST, "YEAST", "0.1", "KG")));
        profile(Map.of("mixerMaxKg", 20, "hydrationMinPct", 60, "hydrationMaxPct", 70));
    }

    private BatchPlan plan(UUID base, UUID hydration) {
        return service.plan(WO, base, hydration, Instant.now(CLOCK));
    }

    @Test
    void computesPercentsTotalsAndWritesOneTrace() {
        BatchPlan p = plan(FLOUR, WATER);
        assertThat(p.totalMassKg()).isEqualByComparingTo("16.800");
        assertThat(p.batchesNeeded()).isEqualTo(1);
        assertThat(p.flagCodes()).isEmpty();
        assertThat(p.lines()).extracting(PlanLine::itemCode).containsExactly("FLOUR", "WATER", "SALT", "YEAST");
        assertThat(p.lines().stream().filter(l -> l.itemId().equals(WATER)).findFirst().orElseThrow().percent()).isEqualByComparingTo("65");
        assertThat(p.lines().stream().filter(l -> l.itemId().equals(SALT)).findFirst().orElseThrow().percent()).isEqualByComparingTo("2");
        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).getSubjectType()).isEqualTo("WORK_ORDER");
        assertThat(p.traceId()).isEqualTo(traces.get(0).getId());
    }

    @Test
    void overCapacityAndHydrationFlags() {
        repo.rows.clear();
        profile(Map.of("mixerMaxKg", 15, "hydrationMinPct", 60, "hydrationMaxPct", 70));
        BatchPlan p = plan(FLOUR, WATER);
        assertThat(p.flagCodes()).containsExactly("MIXER_OVER_CAPACITY");
        assertThat(p.batchesNeeded()).isEqualTo(2);
        reqs.set(1, r(WATER, "WATER", "7.5", "KG"));
        repo.rows.clear();
        profile(Map.of("mixerMaxKg", 20, "hydrationMinPct", 60, "hydrationMaxPct", 70));
        assertThat(plan(FLOUR, WATER).flagCodes()).containsExactly("HYDRATION_OUT_OF_SPEC");
    }

    @Test
    void missingOrZeroBaseIsRejected() {
        assertThatThrownBy(() -> plan(UUID.randomUUID(), WATER)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("BASE_ITEM_MISSING");
        reqs.set(0, r(FLOUR, "FLOUR", "0", "KG"));
        assertThatThrownBy(() -> plan(FLOUR, WATER)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("BASE_ITEM_MISSING");
    }

    @Test
    void hydrationItemMustBeInTheRequirements() {
        assertThatThrownBy(() -> plan(FLOUR, UUID.randomUUID())).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("HYDRATION_ITEM_MISSING");
        assertThatThrownBy(() -> plan(FLOUR, FLOUR)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("HYDRATION_ITEM_MISSING");
    }

    @Test
    void hydrationItemIsOptional() {
        assertThat(plan(FLOUR, null).flagCodes()).isEmpty();
    }

    @Test
    void nonMassUnitIsRejectedNamingTheItem() {
        reqs.add(r(BOX, "BOX-A", "3", "PCS"));
        assertThatThrownBy(() -> plan(FLOUR, WATER)).isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("BOX-A").extracting("code").isEqualTo("NOT_A_MASS_UNIT");
    }

    @Test
    void duplicateRequirementLinesOfOneItemAreSummed() {
        reqs.add(r(FLOUR, "FLOUR", "5", "KG"));
        BatchPlan p = plan(FLOUR, WATER);
        assertThat(p.lines().stream().filter(l -> l.itemId().equals(FLOUR)).findFirst().orElseThrow().massKg()).isEqualByComparingTo("15");
        assertThat(p.lines().stream().filter(l -> l.itemId().equals(WATER)).findFirst().orElseThrow().percent()).isEqualByComparingTo("43.3333");
    }

    @Test
    void draftWorkOrderAndUnknownWorkOrderAreRejected() {
        status = "DRAFT";
        assertThatThrownBy(() -> plan(FLOUR, WATER)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.plan(UUID.randomUUID(), FLOUR, WATER, Instant.now(CLOCK))).isInstanceOf(NotFoundException.class);
    }

    @Test
    void noProfileIsABusinessRuleError() {
        repo.rows.clear();
        assertThatThrownBy(() -> plan(FLOUR, WATER)).isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("PROFILE_MISSING");
    }
}
