package com.pms.support;

import com.pms.engine.profile.ProcessProfile;
import com.pms.engine.profile.ProcessProfileRepository;
import com.pms.engine.profile.ProfileStatus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Test helper: profile storage in memory. */
public class InMemoryProfileRepository implements ProcessProfileRepository {
    public final List<ProcessProfile> rows = new ArrayList<>();

    @Override public Optional<ProcessProfile> findById(UUID id) { return rows.stream().filter(p -> p.getId().equals(id)).findFirst(); }
    @Override public int maxVersion(UUID f, String r, UUID i) {
        return rows.stream().filter(p -> p.getFactoryId().equals(f) && p.getRuleCode().equals(r) && Objects.equals(p.getItemId(), i))
                .mapToInt(ProcessProfile::getVersion).max().orElse(0);
    }
    @Override public List<ProcessProfile> findActive(UUID f, String r, UUID i, LocalDate on) {
        return rows.stream().filter(p -> p.getFactoryId().equals(f) && p.getRuleCode().equals(r)
                && p.getStatus() == ProfileStatus.ACTIVE && !p.getEffectiveFrom().isAfter(on)
                && (p.getItemId() == null || p.getItemId().equals(i))).toList();
    }
    @Override public List<ProcessProfile> list(UUID f, String r) { return rows; }
    @Override public void insert(ProcessProfile p) { rows.add(p); }
    @Override public void updateStatus(UUID id, ProfileStatus s) { findById(id).orElseThrow().setStatus(s); }
}
