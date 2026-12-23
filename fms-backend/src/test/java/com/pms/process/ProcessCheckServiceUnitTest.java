package com.pms.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.engine.RuleRunner;
import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileService;
import com.pms.engine.profile.ProfileTestSupport;
import com.pms.engine.trace.CalculationTrace;
import com.pms.platform.web.BusinessRuleException;
import com.pms.support.InMemoryProfileRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ProcessCheckServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T03:00:00Z"), ZoneOffset.UTC);
    private static final Instant DEVICE = Instant.parse("2026-12-18T02:55:00Z");
    private static final UUID FACTORY = UUID.randomUUID(), ITEM = UUID.randomUUID(), SUBJECT = UUID.randomUUID();

    private final InMemoryProfileRepository repo = new InMemoryProfileRepository();
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final JsonMapper json = JsonMapper.builder().build();
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, json);
    private final ProcessCheckService service = new ProcessCheckService(new RuleRegistry(), profiles, runner, json, CLOCK,
            (factory, type, subject, codes, limit) -> List.of(),
            List.of(new com.pms.platform.process.SubjectItemLookup() {
                public String subjectType() { return "LOT"; }
                public java.util.Optional<UUID> itemOf(UUID id) { return java.util.Optional.ofNullable(subjectItems.get(id)); }
            }));

    private final java.util.Map<UUID, UUID> subjectItems = new java.util.HashMap<>();

    private UUID profile(UUID item, String rule, Map<String, Object> params) {
        ProcessProfile p = profiles.create(FACTORY, rule, item, LocalDate.of(2026, 1, 1), params);
        ProfileTestSupport.activate(profiles, p.getId());
        return p.getId();
    }

    private ProcessCheckService.CheckResult run(String rule, UUID item, String subjectType, UUID subjectId, Map<String, Object> input) {
        return service.run(FACTORY, rule, item, subjectType, subjectId, DEVICE, input);
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo(code);
    }

    @Test
    void anItemThatIsNotTheSubjectsIsRefusedAndAnOmittedOneIsFilledIn() {
        UUID real = UUID.randomUUID();
        subjectItems.put(SUBJECT, real);
        Map<String, Object> in = Map.of("saltMassKg", 1.9, "waterMassKg", 90, "productWaterMassKg", 8);
        assertCode(() -> run("BRINE", UUID.randomUUID(), "LOT", SUBJECT, in), "SUBJECT_ITEM_MISMATCH");
        UUID itemProfile = profile(real, "BRINE", Map.of("saltMinPct", 2.0));
        run("BRINE", null, "LOT", SUBJECT, in);
        assertThat(traces.get(traces.size() - 1).getProfileId()).isEqualTo(itemProfile);
    }

    @Test
    void anUnderSaltedBrineIsBlockingAndTraced() {
        profile(null, "BRINE", Map.of("saltMinPct", 2.0));
        var res = run("BRINE", null, "WORK_ORDER", SUBJECT, Map.of("saltMassKg", 1.9, "waterMassKg", 90, "productWaterMassKg", 8));
        assertThat(res.flags()).extracting(ProcessCheckService.FlagView::code).containsExactly("UNDER_SALTED_SPOILAGE_RISK");
        assertThat(res.blocking()).isTrue();
        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).getSubjectType()).isEqualTo("WORK_ORDER");
        assertThat(traces.get(0).getSubjectId()).isEqualTo(SUBJECT);
        assertThat(res.traceId()).isEqualTo(traces.get(0).getId());
        assertThat(res.metrics()).containsKey("finalSaltPct");
    }

    @Test
    void aGoodRunIsNotBlocking() {
        profile(null, "BRINE", Map.of("saltMinPct", 2.0));
        assertThat(run("BRINE", null, "LOT", SUBJECT, Map.of("saltMassKg", 3, "waterMassKg", 90)).blocking()).isFalse();
    }

    @Test
    void timeSeriesInputWithIsoTimesAndNumbersIsConverted() {
        profile(null, "PU_STERILITY", Map.of("refTempC", 60, "zC", 10, "targetPu", 1));
        var res = run("PU_STERILITY", null, "EQUIPMENT", SUBJECT, Map.of("readings", List.of(
                Map.of("at", "2026-12-18T01:00:00Z", "tempC", 60), Map.of("at", "2026-12-18T01:10:00Z", "tempC", 60))));
        assertThat(res.flags()).extracting(ProcessCheckService.FlagView::code).containsExactly("KILL_STEP_VERIFIED");
        assertThat(traces.get(0).getInputsJson()).contains("2026-12-18T01:00:00Z");
    }

    @Test
    void unknownRuleIsRejected() {
        assertCode(() -> run("NOPE", null, "LOT", SUBJECT, Map.of()), "UNKNOWN_RULE");
        assertCode(() -> run("NET_WEIGHT", null, "LOT", SUBJECT, Map.of()), "UNKNOWN_RULE");
    }

    @Test
    void subjectMustBeAKnownTypeWithAnId() {
        profile(null, "BRINE", Map.of("saltMinPct", 2.0));
        Map<String, Object> in = Map.of("saltMassKg", 3, "waterMassKg", 90);
        assertCode(() -> run("BRINE", null, "PALLET", SUBJECT, in), "SUBJECT_INVALID");
        assertCode(() -> run("BRINE", null, null, SUBJECT, in), "SUBJECT_INVALID");
        assertCode(() -> run("BRINE", null, "LOT", null, in), "SUBJECT_INVALID");
        for (String t : List.of("WORK_ORDER", "LOT", "EQUIPMENT", "WAREHOUSE", "BATCH")) assertThat(run("BRINE", null, t, SUBJECT, in)).isNotNull();
    }

    @Test
    void inputOfTheWrongShapeIsRejected() {
        profile(null, "BRINE", Map.of("saltMinPct", 2.0));
        assertCode(() -> run("BRINE", null, "LOT", SUBJECT, Map.of("saltMassKg", "lots", "waterMassKg", 90)), "INPUT_INVALID");
        assertCode(() -> run("BRINE", null, "LOT", SUBJECT, null), "INPUT_INVALID");
        assertCode(() -> run("BRINE", null, "LOT", SUBJECT, Map.of("saltMassKg", 3, "waterMassKg", 90, "bogus", 1)), "INPUT_INVALID");
        assertThat(traces).isEmpty();
    }

    @Test
    void noActiveProfileIsMissing() {
        assertCode(() -> run("BRINE", null, "LOT", SUBJECT, Map.of("saltMassKg", 3, "waterMassKg", 90)), "PROFILE_MISSING");
        assertThat(traces).isEmpty();
    }

    @Test
    void aRuleRejectingTheInputIsReportedAndNothingIsTraced() {
        profile(null, "BRINE", Map.of("saltMinPct", 2.0));
        assertCode(() -> run("BRINE", null, "LOT", SUBJECT, Map.of("saltMassKg", 0, "waterMassKg", 0)), "RULE_INPUT_INVALID");
        assertThat(traces).isEmpty();
    }

    @Test
    void anItemSpecificProfileWinsOverTheFactoryWideOne() {
        profile(null, "BRINE", Map.of("saltMinPct", 1.0));
        profile(ITEM, "BRINE", Map.of("saltMinPct", 5.0));
        Map<String, Object> in = Map.of("saltMassKg", 3, "waterMassKg", 90);
        assertThat(run("BRINE", null, "LOT", SUBJECT, in).blocking()).isFalse();
        assertThat(run("BRINE", ITEM, "LOT", SUBJECT, in).blocking()).isTrue();
    }

    @Test
    void pearsonRunsWithAnEmptyParamsProfile() {
        profile(null, "PEARSON_STANDARDIZATION", Map.of());
        var res = run("PEARSON_STANDARDIZATION", null, "BATCH", SUBJECT, Map.of("lowPct", 3, "highPct", 33, "targetPct", 12, "batchMassKg", 100));
        assertThat(res.flags()).extracting(ProcessCheckService.FlagView::code).containsExactly("DOSING_ADJUSTED");
        assertThat(res.blocking()).isFalse();
    }

    @Test
    void readBackClampsTheLimitAndPassesTheSubject() {
        List<Integer> limits = new ArrayList<>();
        ProcessCheckService s = new ProcessCheckService(new RuleRegistry(), profiles, runner, json, CLOCK,
                (factory, type, subject, codes, limit) -> { limits.add(limit); return List.of(); }, List.of());
        s.list(FACTORY, "LOT", SUBJECT, 0);
        s.list(FACTORY, "LOT", SUBJECT, 5000);
        s.list(FACTORY, "LOT", SUBJECT, 20);
        assertThat(limits).containsExactly(1, 100, 20);
    }

    @Test
    void readBackOnlyAsksForTheRegisteredProcessRules() {
        List<java.util.Collection<String>> seen = new ArrayList<>();
        ProcessCheckService s = new ProcessCheckService(new RuleRegistry(), profiles, runner, json, CLOCK,
                (factory, type, subject, codes, limit) -> { seen.add(codes); return List.of(); }, List.of());
        s.list(FACTORY, "LOT", SUBJECT, 10);
        assertThat(seen).hasSize(1);
        assertThat(seen.get(0)).containsExactlyInAnyOrderElementsOf(new RuleRegistry().codes());
    }
}
