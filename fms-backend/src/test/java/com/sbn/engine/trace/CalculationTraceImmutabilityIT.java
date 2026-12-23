package com.sbn.engine.trace;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sbn.support.PostgresIT;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). Proves the database refuses to change or remove a trace row. */
class CalculationTraceImmutabilityIT extends PostgresIT {

    @Autowired JdbcTemplate jdbc;

    @Test
    void updateAndDeleteAreRejected() {
        UUID id = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();
        jdbc.update("insert into engine.process_profile(id, factory_id, rule_code, version, effective_from, status) "
                + "values (?, ?, 'AQL_SAMPLING', 1, current_date, 'ACTIVE')", profileId, UUID.randomUUID());
        jdbc.update("""
                insert into engine.calculation_trace(id, factory_id, rule_code, profile_id, profile_version,
                    subject_type, subject_id, inputs, steps, metrics, flags, device_time, server_received_at)
                values (?, ?, 'AQL_SAMPLING', ?, 1, 'LOT', ?, '{}'::jsonb, '[]'::jsonb, '{}'::jsonb, '[]'::jsonb, ?, ?)""",
                id, UUID.randomUUID(), profileId, UUID.randomUUID(),
                java.sql.Timestamp.from(Instant.now()), java.sql.Timestamp.from(Instant.now()));
        assertThatThrownBy(() -> jdbc.update("update engine.calculation_trace set rule_code = 'X' where id = ?", id))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from engine.calculation_trace where id = ?", id))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.execute("truncate engine.calculation_trace"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void activeProfileParamsAreFrozenAndProfileCannotBeDeleted() {
        UUID profileId = UUID.randomUUID();
        jdbc.update("insert into engine.process_profile(id, factory_id, rule_code, version, effective_from, status, params) "
                + "values (?, ?, 'AQL_SAMPLING', 1, current_date, 'ACTIVE', '{\"a\":1}'::jsonb)", profileId, UUID.randomUUID());
        assertThatThrownBy(() -> jdbc.update("update engine.process_profile set params = '{\"a\":2}'::jsonb where id = ?", profileId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from engine.process_profile where id = ?", profileId))
                .isInstanceOf(DataAccessException.class);
        jdbc.update("update engine.process_profile set status = 'RETIRED' where id = ?", profileId);
    }
}
