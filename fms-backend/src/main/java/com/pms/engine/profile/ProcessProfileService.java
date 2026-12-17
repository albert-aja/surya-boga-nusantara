package com.pms.engine.profile;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates, activates and loads process profiles. Rules only ever run against a profile fetched by id. */
@Service
public class ProcessProfileService implements ProfileLookup {

    private final ProcessProfileRepository repo;
    private final Clock clock;

    public ProcessProfileService(ProcessProfileRepository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    @Override
    /** Returns the profile only if it is ACTIVE and already effective; otherwise fails clearly. */
    @Transactional(readOnly = true)
    public ProcessProfile get(UUID id) {
        ProcessProfile p = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Profile not found: " + id));
        if (p.getStatus() != ProfileStatus.ACTIVE) {
            throw new IllegalStateException("Profile " + id + " is not ACTIVE (status " + p.getStatus() + ")");
        }
        if (p.getEffectiveFrom().isAfter(LocalDate.now(clock))) {
            throw new IllegalStateException("Profile " + id + " is not yet effective (from " + p.getEffectiveFrom() + ")");
        }
        return p;
    }

    /** Best ACTIVE profile for the rule on a date: item-specific first, then latest effective date, then highest version. */
    @Transactional(readOnly = true)
    public Optional<ProcessProfile> resolveActive(UUID factoryId, String ruleCode, UUID itemId, LocalDate onDate) {
        return repo.findActive(factoryId, ruleCode, itemId, onDate).stream().max(
                Comparator.comparing((ProcessProfile p) -> p.getItemId() != null)
                        .thenComparing(ProcessProfile::getEffectiveFrom)
                        .thenComparingInt(ProcessProfile::getVersion));
    }

    @Transactional(readOnly = true)
    public ProcessProfile getFor(UUID factoryId, String ruleCode, UUID itemId, LocalDate onDate) {
        return resolveActive(factoryId, ruleCode, itemId, onDate)
                .orElseThrow(() -> new IllegalStateException("No active profile for rule " + ruleCode));
    }

    /** New DRAFT profile; version = highest existing for (factory, rule, item) + 1. */
    @Transactional
    public ProcessProfile create(UUID factoryId, String ruleCode, UUID itemId, LocalDate effectiveFrom,
                                 Map<String, Object> params) {
        ProcessProfile p = new ProcessProfile();
        p.setId(UUID.randomUUID());
        p.setFactoryId(factoryId);
        p.setRuleCode(ruleCode);
        p.setItemId(itemId);
        p.setVersion(repo.maxVersion(factoryId, ruleCode, itemId) + 1);
        p.setEffectiveFrom(effectiveFrom);
        p.setStatus(ProfileStatus.DRAFT);
        p.setParams(params == null ? Map.of() : params);
        repo.insert(p);
        return p;
    }

    @Transactional
    public void activate(UUID id) {
        ProcessProfile p = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Profile not found: " + id));
        if (p.getStatus() != ProfileStatus.DRAFT) {
            throw new IllegalStateException("Only a DRAFT profile can be activated (status " + p.getStatus() + ")");
        }
        repo.updateStatus(id, ProfileStatus.ACTIVE);
    }

    /** Called by the approval handler. Activates a DRAFT; an already ACTIVE profile is left alone (idempotent). */
    @Transactional
    void completeActivation(UUID id) {
        ProcessProfile p = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Profile not found: " + id));
        if (p.getStatus() == ProfileStatus.ACTIVE) return;
        activate(id);
    }

    @Transactional(readOnly = true)
    public ProcessProfile find(UUID id) {
        return repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Profile not found: " + id));
    }

    @Transactional(readOnly = true)
    public java.util.List<ProcessProfile> list(UUID factoryId, String ruleCode) {
        return repo.list(factoryId, ruleCode);
    }

    @Transactional
    public void retire(UUID id) {
        ProcessProfile p = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Profile not found: " + id));
        if (p.getStatus() != ProfileStatus.ACTIVE) {
            throw new IllegalStateException("Only an ACTIVE profile can be retired (status " + p.getStatus() + ")");
        }
        repo.updateStatus(id, ProfileStatus.RETIRED);
    }
}
