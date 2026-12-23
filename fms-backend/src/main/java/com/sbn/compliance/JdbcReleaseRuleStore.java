package com.sbn.compliance;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReleaseRuleStore implements ReleaseRuleStore {

    private final JdbcTemplate jdbc;

    JdbcReleaseRuleStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ReleaseRules> find(UUID itemId) {
        return jdbc.query("select item_id, bpom_required, qa_release_required, bpom_reg_no, batch_code_pattern, "
                + "bpom_valid_from, bpom_valid_until "
                + "from compliance.item_release_rule where item_id = ?", (rs, n) -> new ReleaseRules(
                rs.getObject("item_id", UUID.class), rs.getBoolean("bpom_required"), rs.getBoolean("qa_release_required"),
                rs.getString("bpom_reg_no"), rs.getString("batch_code_pattern"),
                rs.getObject("bpom_valid_from", java.time.LocalDate.class), rs.getObject("bpom_valid_until", java.time.LocalDate.class)), itemId).stream().findFirst();
    }

    @Override
    public void upsert(ReleaseRules r) {
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_required, qa_release_required, bpom_reg_no, batch_code_pattern, bpom_valid_from, bpom_valid_until) "
                + "values (?, ?, ?, ?, ?, ?, ?) on conflict (item_id) do update set bpom_required = excluded.bpom_required, "
                + "qa_release_required = excluded.qa_release_required, bpom_reg_no = excluded.bpom_reg_no, "
                + "batch_code_pattern = excluded.batch_code_pattern, bpom_valid_from = excluded.bpom_valid_from, "
                + "bpom_valid_until = excluded.bpom_valid_until, updated_at = now()",
                r.itemId(), r.bpomRequired(), r.qaReleaseRequired(), r.bpomRegNo(), r.batchCodePattern(), r.bpomValidFrom(), r.bpomValidUntil());
    }
}
