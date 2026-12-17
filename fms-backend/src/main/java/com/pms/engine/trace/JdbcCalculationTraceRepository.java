package com.pms.engine.trace;

import java.sql.Timestamp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCalculationTraceRepository implements CalculationTraceRepository {

    private final JdbcTemplate jdbc;

    JdbcCalculationTraceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(CalculationTrace t) {
        jdbc.update("""
                insert into engine.calculation_trace(id, factory_id, rule_code, profile_id, profile_version,
                    subject_type, subject_id, inputs, steps, metrics, flags, cost_impact, cost_currency,
                    device_time, server_received_at, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?)""",
                t.getId(), t.getFactoryId(), t.getRuleCode(), t.getProfileId(), t.getProfileVersion(),
                t.getSubjectType(), t.getSubjectId(), t.getInputsJson(), t.getStepsJson(), t.getMetricsJson(),
                t.getFlagsJson(), t.getCostImpact(), t.getCostCurrency(),
                Timestamp.from(t.getDeviceTime()), Timestamp.from(t.getServerReceivedAt()), t.getCreatedBy());
    }
}
