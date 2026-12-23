package com.sbn.engine.profile;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcProcessProfileRepository implements ProcessProfileRepository {

    private static final UUID NIL = new UUID(0L, 0L);

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    JdbcProcessProfileRepository(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<ProcessProfile> findById(UUID id) {
        return jdbc.query("""
                select id, factory_id, rule_code, item_id, version, effective_from, status, params::text as params
                  from engine.process_profile where id = ?""", this::map, id).stream().findFirst();
    }

    @Override
    public List<ProcessProfile> findActive(UUID factoryId, String ruleCode, UUID itemId, LocalDate onDate) {
        return jdbc.query("""
                select id, factory_id, rule_code, item_id, version, effective_from, status, params::text as params
                  from engine.process_profile
                 where factory_id = ? and rule_code = ? and status = 'ACTIVE' and effective_from <= ?
                   and (item_id is null or item_id = ?)""", this::map,
                factoryId, ruleCode, Date.valueOf(onDate), itemId);
    }

    @Override
    public List<ProcessProfile> list(UUID factoryId, String ruleCode) {
        return jdbc.query("""
                select id, factory_id, rule_code, item_id, version, effective_from, status, params::text as params
                  from engine.process_profile
                 where factory_id = ? and (?::text is null or rule_code = ?)
                 order by rule_code, version desc""", this::map, factoryId, ruleCode, ruleCode);
    }

    private ProcessProfile map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        {
            ProcessProfile p = new ProcessProfile();
            p.setId(rs.getObject("id", UUID.class));
            p.setFactoryId(rs.getObject("factory_id", UUID.class));
            p.setRuleCode(rs.getString("rule_code"));
            p.setItemId(rs.getObject("item_id", UUID.class));
            p.setVersion(rs.getInt("version"));
            p.setEffectiveFrom(rs.getDate("effective_from").toLocalDate());
            p.setStatus(ProfileStatus.valueOf(rs.getString("status")));
            @SuppressWarnings("unchecked")
            Map<String, Object> params = json.readValue(rs.getString("params"), Map.class);
            p.setParams(params);
            return p;
        }
    }

    @Override
    public int maxVersion(UUID factoryId, String ruleCode, UUID itemId) {
        Integer v = jdbc.queryForObject("""
                select coalesce(max(version), 0) from engine.process_profile
                 where factory_id = ? and rule_code = ? and coalesce(item_id, ?) = ?""",
                Integer.class, factoryId, ruleCode, NIL, itemId == null ? NIL : itemId);
        return v == null ? 0 : v;
    }

    @Override
    public void insert(ProcessProfile p) {
        jdbc.update("""
                insert into engine.process_profile(id, factory_id, rule_code, item_id, version, effective_from, status, params)
                values (?, ?, ?, ?, ?, ?, ?, ?::jsonb)""",
                p.getId(), p.getFactoryId(), p.getRuleCode(), p.getItemId(), p.getVersion(),
                Date.valueOf(p.getEffectiveFrom()), p.getStatus().name(), json.writeValueAsString(p.getParams()));
    }

    @Override
    public void updateStatus(UUID id, ProfileStatus status) {
        jdbc.update("update engine.process_profile set status = ? where id = ?", status.name(), id);
    }
}
