package com.sbn.wo;

import java.sql.Timestamp;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcStepReadingStore implements StepReadingStore {

    private final JdbcTemplate jdbc;

    JdbcStepReadingStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UUID insertWeight(UUID woId, int seq, Instant at, BigDecimal kg, UUID by) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into wo.wo_weight_reading(id, wo_id, operation_seq, measured_at, weight_kg, recorded_by) values (?, ?, ?, ?, ?, ?)",
                id, woId, seq, Timestamp.from(at), kg, by);
        return id;
    }

    @Override
    public List<WeightRow> weights(UUID woId, int seq) {
        return jdbc.query("select id, measured_at, weight_kg from wo.wo_weight_reading where wo_id = ? and operation_seq = ? order by measured_at",
                (rs, n) -> new WeightRow(rs.getObject("id", UUID.class), rs.getTimestamp("measured_at").toInstant(), rs.getBigDecimal("weight_kg")), woId, seq);
    }

    @Override
    public void insertCheck(StepCheck c) {
        jdbc.update("insert into wo.wo_step_check(id, wo_id, operation_seq, rule_code, trace_id, flag_codes) values (?, ?, ?, ?, ?, ?)",
                c.id(), c.woId(), c.seq(), c.ruleCode(), c.traceId(), c.flagCodes());
    }

    @Override
    public List<StepCheck> checks(UUID woId, int seq) {
        return jdbc.query("select id, wo_id, operation_seq, rule_code, trace_id, flag_codes from wo.wo_step_check "
                + "where wo_id = ? and operation_seq = ? order by created_at", (rs, n) -> new StepCheck(
                rs.getObject("id", UUID.class), rs.getObject("wo_id", UUID.class), rs.getInt("operation_seq"),
                rs.getString("rule_code"), rs.getObject("trace_id", UUID.class), rs.getString("flag_codes"), null), woId, seq);
    }
}
