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
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProcessProfileServiceUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T00:00:00Z"), ZoneOffset.UTC);
    private static final UUID FACTORY = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID();

    static class FakeRepo implements ProcessProfileRepository {
        final List<ProcessProfile> rows = new ArrayList<>();

        @Override public Optional<ProcessProfile> findById(UUID id) {
            return rows.stream().filter(p -> p.getId().equals(id)).findFirst();
        }
        @Override public int maxVersion(UUID factoryId, String ruleCode, UUID itemId) {
            return rows.stream()
                    .filter(p -> p.getFactoryId().equals(factoryId) && p.getRuleCode().equals(ruleCode)
                            && java.util.Objects.equals(p.getItemId(), itemId))
                    .mapToInt(ProcessProfile::getVersion).max().orElse(0);
        }
        @Override public List<ProcessProfile> findActive(UUID f, String r, UUID i, java.time.LocalDate on) {
            return rows.stream().filter(p -> p.getFactoryId().equals(f) && p.getRuleCode().equals(r)
                    && p.getStatus() == ProfileStatus.ACTIVE && !p.getEffectiveFrom().isAfter(on)
                    && (p.getItemId() == null || p.getItemId().equals(i))).toList();
        }
        @Override public List<ProcessProfile> list(UUID f, String r) { return rows; }
        @Override public void insert(ProcessProfile p) { rows.add(p); }
        @Override public void updateStatus(UUID id, ProfileStatus status) {
            findById(id).orElseThrow().setStatus(status);
        }
    }

    private final FakeRepo repo = new FakeRepo();
    private final ProcessProfileService service = new ProcessProfileService(repo, CLOCK);

    @Test
    void get_rejectsFutureEffectiveFrom() {
        ProcessProfile p = service.create(FACTORY, "AQL_SAMPLING", ITEM, LocalDate.of(2026, 12, 18), Map.of());
        service.activate(p.getId());
        assertThatThrownBy(() -> service.get(p.getId()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("not yet effective");
    }

    @Test
    void get_rejectsDraftProfile() {
        ProcessProfile p = service.create(FACTORY, "AQL_SAMPLING", ITEM, LocalDate.of(2026, 12, 1), Map.of());
        assertThatThrownBy(() -> service.get(p.getId()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("not ACTIVE");
    }

    @Test
    void get_returnsActiveEffectiveProfile() {
        ProcessProfile p = service.create(FACTORY, "AQL_SAMPLING", ITEM, LocalDate.of(2026, 12, 17), Map.of("acceptMaxDefectPct", 2.0));
        service.activate(p.getId());
        assertThat(service.get(p.getId()).getParams()).containsEntry("acceptMaxDefectPct", 2.0);
    }

    @Test
    void get_unknownIdIsRejected() {
        assertThatThrownBy(() -> service.get(UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not found");
    }

    @Test
    void create_incrementsVersionPerRuleAndItem() {
        ProcessProfile a1 = service.create(FACTORY, "AQL_SAMPLING", ITEM, LocalDate.of(2026, 12, 1), Map.of());
        ProcessProfile a2 = service.create(FACTORY, "AQL_SAMPLING", ITEM, LocalDate.of(2026, 12, 2), Map.of());
        ProcessProfile q1 = service.create(FACTORY, "Q10_SHELF_LIFE", ITEM, LocalDate.of(2026, 12, 1), Map.of());
        ProcessProfile other = service.create(FACTORY, "AQL_SAMPLING", UUID.randomUUID(), LocalDate.of(2026, 12, 1), Map.of());
        assertThat(a1.getVersion()).isEqualTo(1);
        assertThat(a2.getVersion()).isEqualTo(2);
        assertThat(q1.getVersion()).isEqualTo(1);
        assertThat(other.getVersion()).isEqualTo(1);
    }

    @Test
    void activate_unknownOrAlreadyRetiredIsRejected() {
        assertThatThrownBy(() -> service.activate(UUID.randomUUID())).isInstanceOf(IllegalArgumentException.class);
        ProcessProfile p = service.create(FACTORY, "AQL_SAMPLING", ITEM, LocalDate.of(2026, 12, 1), Map.of());
        service.activate(p.getId());
        service.retire(p.getId());
        assertThatThrownBy(() -> service.activate(p.getId())).isInstanceOf(IllegalStateException.class);
    }
}
