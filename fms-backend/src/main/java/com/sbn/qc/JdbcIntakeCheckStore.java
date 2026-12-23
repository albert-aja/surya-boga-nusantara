package com.sbn.qc;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIntakeCheckStore implements IntakeCheckStore {

    private final JdbcTemplate jdbc;

    JdbcIntakeCheckStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(InspectionCheck c) {
        jdbc.update("insert into qc.inspection_check(id, inspection_id, rule_code, trace_id, flag_codes, blocking) values (?, ?, ?, ?, ?, ?)",
                c.id(), c.inspectionId(), c.ruleCode(), c.traceId(), c.flagCodes(), c.blocking());
    }

    @Override
    public List<InspectionCheck> list(UUID inspectionId) {
        return jdbc.query("select id, inspection_id, rule_code, trace_id, flag_codes, blocking from qc.inspection_check "
                + "where inspection_id = ? order by created_at", (rs, n) -> new InspectionCheck(
                rs.getObject("id", UUID.class), rs.getObject("inspection_id", UUID.class), rs.getString("rule_code"),
                rs.getObject("trace_id", UUID.class), rs.getString("flag_codes"), rs.getBoolean("blocking")), inspectionId);
    }

    @Override
    public boolean hasBlocking(UUID inspectionId) {
        Integer n = jdbc.queryForObject("select count(*) from qc.inspection_check where inspection_id = ? and blocking", Integer.class, inspectionId);
        return n != null && n > 0;
    }
}
