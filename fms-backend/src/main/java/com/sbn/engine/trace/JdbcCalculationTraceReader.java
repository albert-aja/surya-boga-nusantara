package com.sbn.engine.trace;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCalculationTraceReader implements CalculationTraceReader {

    private final JdbcTemplate jdbc;

    JdbcCalculationTraceReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TraceView> forSubject(UUID factoryId, String subjectType, UUID subjectId, java.util.Collection<String> ruleCodes, int limit) {
        if (ruleCodes == null || ruleCodes.isEmpty()) return List.of();
        int capped = Math.max(1, Math.min(100, limit));
        return jdbc.query("""
                select id, rule_code, profile_id, profile_version, subject_type, subject_id,
                       inputs::text, metrics::text, flags::text, device_time, server_received_at
                from engine.calculation_trace
                where factory_id = ? and subject_type = ? and subject_id = ? and rule_code = any(?)
                order by server_received_at desc, id
                limit ?""",
                (rs, i) -> new TraceView(rs.getObject("id", UUID.class), rs.getString("rule_code"), rs.getObject("profile_id", UUID.class),
                        rs.getInt("profile_version"), rs.getString("subject_type"), rs.getObject("subject_id", UUID.class),
                        rs.getString(7), rs.getString(8), rs.getString(9),
                        rs.getTimestamp("device_time").toInstant(), rs.getTimestamp("server_received_at").toInstant()),
                factoryId, subjectType, subjectId, ruleCodes.toArray(new String[0]), capped);
    }
}
