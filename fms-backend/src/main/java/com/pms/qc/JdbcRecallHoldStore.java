package com.pms.qc;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRecallHoldStore implements RecallHoldStore {

    private final JdbcTemplate jdbc;

    JdbcRecallHoldStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> activeHoldRecallNo(UUID lotId) {
        return jdbc.queryForList("""
                select r.no
                  from qc.recall r
                 where r.status in ('OPEN', 'ACTION_IN_PROGRESS')
                   and (exists (select 1 from qc.recall_finding f
                                 where f.recall_id = r.id and f.lot_id = ? and f.status in ('FOUND', 'QUARANTINED'))
                        or exists (select 1 from qc.recall_subject s
                                    where s.recall_id = r.id and s.subject_type = 'LOT' and s.subject_id = ?))
                 order by r.opened_at
                 limit 1""", String.class, lotId, lotId).stream().findFirst();
    }
}
