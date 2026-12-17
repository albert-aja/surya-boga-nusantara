package com.pms.engine.profile;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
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

    @Transactional
    public void retire(UUID id) {
        ProcessProfile p = repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Profile not found: " + id));
        if (p.getStatus() != ProfileStatus.ACTIVE) {
            throw new IllegalStateException("Only an ACTIVE profile can be retired (status " + p.getStatus() + ")");
        }
        repo.updateStatus(id, ProfileStatus.RETIRED);
    }
}
