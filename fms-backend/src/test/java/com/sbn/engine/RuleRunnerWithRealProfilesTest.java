package com.sbn.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileRepository;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.profile.ProfileTestSupport;
import com.sbn.engine.profile.ProfileStatus;
import com.sbn.engine.rules.AqlInput;
import com.sbn.engine.rules.AqlSamplingRule;
import com.sbn.engine.trace.CalculationTrace;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** RuleRunner wired to the real ProcessProfileService (in-memory repo): the Review Focus cases. */
class RuleRunnerWithRealProfilesTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC);
    private static final UUID FACTORY = UUID.randomUUID();
    private static final Map<String, Object> PARAMS = Map.of("acceptMaxDefectPct", 2.0, "conditionalMaxDefectPct", 4.0);

    private final List<ProcessProfile> rows = new ArrayList<>();
    private final List<CalculationTrace> traces = new ArrayList<>();
    private final ProcessProfileRepository repo = new ProcessProfileRepository() {
        public Optional<ProcessProfile> findById(UUID id) { return rows.stream().filter(p -> p.getId().equals(id)).findFirst(); }
        public int maxVersion(UUID f, String r, UUID i) {
            return rows.stream().filter(p -> p.getFactoryId().equals(f) && p.getRuleCode().equals(r) && Objects.equals(p.getItemId(), i))
                    .mapToInt(ProcessProfile::getVersion).max().orElse(0);
        }
        public List<ProcessProfile> findActive(UUID f, String r, UUID i, LocalDate on) { return List.of(); }
        public List<ProcessProfile> list(UUID f, String r) { return rows; }
        public void insert(ProcessProfile p) { rows.add(p); }
        public void updateStatus(UUID id, ProfileStatus s) { findById(id).orElseThrow().setStatus(s); }
    };
    private final ProcessProfileService profiles = new ProcessProfileService(repo, CLOCK);
    private final RuleRunner runner = new RuleRunner(profiles, traces::add, CLOCK, JsonMapper.builder().build());
    private final AqlSamplingRule rule = new AqlSamplingRule();

    private ProcessProfile active(LocalDate from) {
        ProcessProfile p = profiles.create(FACTORY, "AQL_SAMPLING", null, from, PARAMS);
        ProfileTestSupport.activate(profiles, p.getId());
        return p;
    }

    private CalculationTrace run(UUID profileId, UUID factory) {
        return runner.run(rule, profileId, new AqlInput(50, 1), Instant.now(CLOCK),
                new TraceContext(factory, "LOT", UUID.randomUUID(), null, null));
    }

    @Test
    void futureDatedProfileIsRejectedByTheRunner() {
        ProcessProfile p = active(LocalDate.of(2026, 12, 18));
        assertThatThrownBy(() -> run(p.getId(), FACTORY)).isInstanceOf(IllegalStateException.class);
        assertThat(traces).isEmpty();
    }

    @Test
    void draftProfileIsRejectedByTheRunner() {
        ProcessProfile p = profiles.create(FACTORY, "AQL_SAMPLING", null, LocalDate.of(2026, 12, 1), PARAMS);
        assertThatThrownBy(() -> run(p.getId(), FACTORY)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void runnerUsesTheRequestedVersionNotTheLatest() {
        ProcessProfile v1 = active(LocalDate.of(2026, 12, 1));
        ProcessProfile v2 = active(LocalDate.of(2026, 12, 2));
        CalculationTrace t = run(v1.getId(), FACTORY);
        assertThat(t.getProfileId()).isEqualTo(v1.getId());
        assertThat(t.getProfileVersion()).isEqualTo(1);
        assertThat(run(v2.getId(), FACTORY).getProfileVersion()).isEqualTo(2);
    }

    @Test
    void runnerRejectsContextFactoryDifferentFromProfileFactory() {
        ProcessProfile p = active(LocalDate.of(2026, 12, 1));
        assertThatThrownBy(() -> run(p.getId(), UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("factory");
        assertThat(traces).isEmpty();
    }
}
