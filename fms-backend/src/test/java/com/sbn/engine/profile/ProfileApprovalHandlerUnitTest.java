package com.sbn.engine.profile;

import static org.assertj.core.api.Assertions.assertThat;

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

class ProfileApprovalHandlerUnitTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-17T00:00:00Z"), ZoneOffset.UTC);
    private final List<ProcessProfile> rows = new ArrayList<>();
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
    private final ProcessProfileService service = new ProcessProfileService(repo, CLOCK);
    private final ProfileApprovalHandler handler = new ProfileApprovalHandler(service);

    private ProcessProfile draft() {
        return service.create(UUID.randomUUID(), "AQL_SAMPLING", null, LocalDate.of(2026, 12, 1), Map.of());
    }

    @Test
    void supportsOnlyProcessProfileDocs() {
        assertThat(handler.supports("PROCESS_PROFILE")).isTrue();
        assertThat(handler.supports("BOM_VERSION")).isFalse();
    }

    @Test
    void approvalActivatesADraft() {
        ProcessProfile p = draft();
        handler.onApproved(p.getId(), UUID.randomUUID(), "ok");
        assertThat(p.getStatus()).isEqualTo(ProfileStatus.ACTIVE);
    }

    @Test
    void approvalOfAnAlreadyActiveProfileIsANoOp() {
        ProcessProfile p = draft();
        handler.onApproved(p.getId(), UUID.randomUUID(), "ok");
        handler.onApproved(p.getId(), UUID.randomUUID(), "again");
        assertThat(p.getStatus()).isEqualTo(ProfileStatus.ACTIVE);
    }

    @Test
    void rejectionAndCancellationLeaveItDraft() {
        ProcessProfile p = draft();
        handler.onRejected(p.getId(), UUID.randomUUID(), "no");
        handler.onCancelled(p.getId(), UUID.randomUUID());
        assertThat(p.getStatus()).isEqualTo(ProfileStatus.DRAFT);
    }
}
