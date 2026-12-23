package com.sbn.qc;

import com.sbn.platform.compliance.LotReleaseBlocker;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A lot with an open non-conformance cannot go to AVAILABLE. Open means not yet decided, or decided as
 * anything other than use-as-is and not yet closed.
 */
@Service
class NcrHoldBlocker implements LotReleaseBlocker {

    private final JdbcTemplate jdbc;

    NcrHoldBlocker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID lotId) {
        return open(lotId, null);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> useBlockReason(UUID lotId, UUID docId) {
        return open(lotId, docId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean permitsIssue(UUID lotId, UUID docId) {
        return !jdbc.queryForList("select id from qc.rework_request where lot_id = ? and wo_id = ? and status = 'IN_PROGRESS'",
                UUID.class, lotId, docId).isEmpty();
    }

    /** The first open report on the lot; a report whose rework runs on {@code exemptWoId} does not count. */
    private Optional<String> open(UUID lotId, UUID exemptWoId) {
        List<String> open = jdbc.queryForList("""
                select n.no from qc.ncr n
                 where n.lot_id = ?
                   and (n.status in ('OPEN','SUBMITTED') or (n.status = 'APPROVED' and n.disposition <> 'USE_AS_IS'))
                   and not exists (select 1 from qc.rework_request r
                                    where r.ncr_id = n.id and r.status = 'IN_PROGRESS' and r.wo_id = ?)
                 order by n.no limit 1""", String.class, lotId, exemptWoId);
        return open.stream().findFirst()
                .map(no -> "Lot has an open non-conformance " + no + "; it can be released after that report is decided or closed");
    }
}
