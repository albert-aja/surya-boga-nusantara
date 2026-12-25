package com.sbn.engine.profile;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The profile of a rule that has no parameters. A trace must name a profile, and there is nothing in this one for anybody to
 * approve, so it is made ACTIVE the first time a factory needs it.
 */
@Component
public class BuiltInProfiles {

    private final ProcessProfileService profiles;
    private final JdbcTemplate jdbc;

    BuiltInProfiles(ProcessProfileService profiles, JdbcTemplate jdbc) {
        this.profiles = profiles;
        this.jdbc = jdbc;
    }

    @Transactional
    public UUID ensure(UUID factoryId, String ruleCode, LocalDate today) {
        var active = profiles.resolveActive(factoryId, ruleCode, null, today);
        if (active.isPresent()) return active.get().getId();
        // Two first uses at once pick the same version number; the second insert does nothing and reads the first.
        jdbc.update("""
                insert into engine.process_profile(id, factory_id, rule_code, version, effective_from, status, params)
                select gen_random_uuid(), ?, ?, coalesce(max(version), 0) + 1, ?, 'ACTIVE', '{}'::jsonb
                  from engine.process_profile where factory_id = ? and rule_code = ? and item_id is null
                on conflict do nothing""", factoryId, ruleCode, today, factoryId, ruleCode);
        return profiles.resolveActive(factoryId, ruleCode, null, today).orElseThrow().getId();
    }
}
