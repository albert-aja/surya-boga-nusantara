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
    public boolean blocksUse() {
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> blockReason(UUID lotId) {
        List<String> open = jdbc.queryForList("""
                select no from qc.ncr
                 where lot_id = ?
                   and (status in ('OPEN','SUBMITTED') or (status = 'APPROVED' and disposition <> 'USE_AS_IS'))
                 order by no limit 1""", String.class, lotId);
        return open.stream().findFirst()
                .map(no -> "Lot has an open non-conformance " + no + "; it can be released after that report is decided or closed");
    }
}
