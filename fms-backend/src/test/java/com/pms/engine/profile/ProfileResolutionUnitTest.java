package com.pms.engine.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

class ProfileResolutionUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T00:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);
    private static final UUID FACTORY = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID();

    private final List<ProcessProfile> rows = new ArrayList<>();
    private final ProcessProfileRepository repo = new ProcessProfileRepository() {
        public Optional<ProcessProfile> findById(UUID id) { return rows.stream().filter(p -> p.getId().equals(id)).findFirst(); }
        public int maxVersion(UUID f, String r, UUID i) {
            return rows.stream().filter(p -> p.getFactoryId().equals(f) && p.getRuleCode().equals(r) && Objects.equals(p.getItemId(), i))
                    .mapToInt(ProcessProfile::getVersion).max().orElse(0);
        }
        public List<ProcessProfile> list(UUID f, String r) { return rows; }
        public void insert(ProcessProfile p) { rows.add(p); }
        public void updateStatus(UUID id, ProfileStatus s) { findById(id).orElseThrow().setStatus(s); }
        public List<ProcessProfile> findActive(UUID f, String r, UUID i, LocalDate on) {
            return rows.stream().filter(p -> p.getFactoryId().equals(f) && p.getRuleCode().equals(r)
                    && p.getStatus() == ProfileStatus.ACTIVE && !p.getEffectiveFrom().isAfter(on)
                    && (p.getItemId() == null || p.getItemId().equals(i))).toList();
        }
    };
    private final ProcessProfileService service = new ProcessProfileService(repo, CLOCK);

    private ProcessProfile profile(UUID factory, UUID item, String from, boolean activate) {
        ProcessProfile p = service.create(factory, "AQL_SAMPLING", item, LocalDate.parse(from), Map.of());
        if (activate) service.activate(p.getId());
        return p;
    }

    @Test
    void itemSpecificBeatsFactoryWide() {
        profile(FACTORY, null, "2026-12-01", true);
        ProcessProfile specific = profile(FACTORY, ITEM, "2026-11-01", true);
        assertThat(service.resolveActive(FACTORY, "AQL_SAMPLING", ITEM, TODAY)).get().isEqualTo(specific);
    }

    @Test
    void laterEffectiveFromWinsThenHigherVersion() {
        profile(FACTORY, null, "2026-11-01", true);
        ProcessProfile later = profile(FACTORY, null, "2026-12-01", true);
        assertThat(service.resolveActive(FACTORY, "AQL_SAMPLING", null, TODAY)).get().isEqualTo(later);
        ProcessProfile sameDateHigherVersion = profile(FACTORY, null, "2026-12-01", true);
        assertThat(service.resolveActive(FACTORY, "AQL_SAMPLING", null, TODAY)).get().isEqualTo(sameDateHigherVersion);
    }

    @Test
    void draftRetiredAndFutureAreIgnored() {
        profile(FACTORY, null, "2026-12-01", false);
        ProcessProfile retired = profile(FACTORY, null, "2026-12-02", true);
        service.retire(retired.getId());
        profile(FACTORY, null, "2026-12-18", true);
        assertThat(service.resolveActive(FACTORY, "AQL_SAMPLING", null, TODAY)).isEmpty();
        assertThatThrownBy(() -> service.getFor(FACTORY, "AQL_SAMPLING", null, TODAY))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("No active profile for rule AQL_SAMPLING");
    }

    @Test
    void otherFactoryIsNeverReturned() {
        profile(UUID.randomUUID(), null, "2026-12-01", true);
        assertThat(service.resolveActive(FACTORY, "AQL_SAMPLING", null, TODAY)).isEmpty();
    }
}
