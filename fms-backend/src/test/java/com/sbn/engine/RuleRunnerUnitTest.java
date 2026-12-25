package com.sbn.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.core.Flag;
import com.sbn.engine.core.Rule;
import com.sbn.engine.core.RuleResult;
import com.sbn.engine.core.Severity;
import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProfileLookup;
import com.sbn.engine.profile.ProfileStatus;
import com.sbn.engine.trace.CalculationTrace;
import com.sbn.engine.trace.CalculationTraceRepository;
import com.sbn.platform.audit.AuditablePrincipal;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

class RuleRunnerUnitTest {

    private static final Instant SERVER_NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final Instant DEVICE = Instant.parse("2026-12-17T09:58:00Z");
    private static final UUID FACTORY = UUID.randomUUID();

    private final List<CalculationTrace> saved = new ArrayList<>();
    private final CalculationTraceRepository repo = saved::add;
    private final ProcessProfile profile = profile("TEST_RULE", 3);
    private final ProfileLookup lookup = id -> profile;
    private final RuleRunner runner = new RuleRunner(lookup, repo,
            Clock.fixed(SERVER_NOW, ZoneOffset.UTC), JsonMapper.builder().build());

    private static ProcessProfile profile(String ruleCode, int version) {
        ProcessProfile p = new ProcessProfile();
        p.setId(UUID.randomUUID());
        p.setFactoryId(FACTORY);
        p.setRuleCode(ruleCode);
        p.setVersion(version);
        p.setEffectiveFrom(LocalDate.of(2026, 12, 1));
        p.setStatus(ProfileStatus.ACTIVE);
        p.setParams(Map.of("limit", 5));
        return p;
    }

    private static Rule<Map<String, Object>> rule(String code) {
        return new Rule<>() {
            public String code() { return code; }
            public RuleResult evaluate(Map<String, Object> input, Map<String, Object> params) {
                return new RuleResult(Map.of("value", new BigDecimal("1.50")),
                        List.of(new Flag("SOME_FLAG", Severity.WARN)), List.of("step one"));
            }
        };
    }

    private CalculationTrace run(Rule<Map<String, Object>> r) {
        return runner.run(r, profile.getId(), Map.of("x", 1), DEVICE,
                new TraceContext(FACTORY, "LOT", UUID.randomUUID(), new BigDecimal("12.50"), "IDR"));
    }

    @Test
    void run_storesProfileIdAndVersionFromProfile() {
        CalculationTrace t = run(rule("TEST_RULE"));
        assertThat(t.getProfileId()).isEqualTo(profile.getId());
        assertThat(t.getProfileVersion()).isEqualTo(3);
        assertThat(t.getRuleCode()).isEqualTo("TEST_RULE");
        assertThat(saved).containsExactly(t);
    }

    @Test
    void run_storesDeviceTimeAndServerTime() {
        CalculationTrace t = run(rule("TEST_RULE"));
        assertThat(t.getDeviceTime()).isEqualTo(DEVICE);
        assertThat(t.getServerReceivedAt()).isEqualTo(SERVER_NOW);
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void run_stampsTheSignedInStaffAsCreator() {
        UUID staff = UUID.randomUUID();
        AuditablePrincipal principal = () -> staff;
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(principal, "n/a"));

        assertThat(run(rule("TEST_RULE")).getCreatedBy()).isEqualTo(staff);
    }

    @Test
    void run_leavesCreatorNullWithoutAUser() {
        assertThat(run(rule("TEST_RULE")).getCreatedBy()).isNull();
    }

    @Test
    void run_rejectsRuleCodeNotMatchingProfileRuleCode() {
        assertThatThrownBy(() -> run(rule("OTHER_RULE")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("does not match");
        assertThat(saved).isEmpty();
    }

    @Test
    void run_propagatesFlagsMetricsStepsAndCost() {
        CalculationTrace t = run(rule("TEST_RULE"));
        assertThat(t.getFlagsJson()).contains("SOME_FLAG").contains("WARN");
        assertThat(t.getMetricsJson()).contains("value");
        assertThat(t.getStepsJson()).contains("step one");
        assertThat(t.getInputsJson()).contains("\"x\"");
        assertThat(t.getCostImpact()).isEqualByComparingTo("12.50");
        assertThat(t.getCostCurrency()).isEqualTo("IDR");
    }
}
