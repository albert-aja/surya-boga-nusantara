package com.sbn.compliance;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLotHoldStore implements LotHoldStore {

    private static final String COLS = "id, factory_id, lot_id, receipt_line_id, flag_codes, trace_id, status, override_reason, overridden_by, overridden_at, override_requested_by";
    private static final RowMapper<LotHold> MAP = (rs, n) -> {
        Timestamp at = rs.getTimestamp("overridden_at");
        return new LotHold(rs.getObject("id", UUID.class), rs.getObject("factory_id", UUID.class), rs.getObject("lot_id", UUID.class),
                rs.getObject("receipt_line_id", UUID.class), rs.getString("flag_codes"), rs.getObject("trace_id", UUID.class),
                rs.getString("status"), rs.getString("override_reason"), rs.getObject("overridden_by", UUID.class),
                at == null ? null : at.toInstant(), rs.getObject("override_requested_by", UUID.class));
    };

    private final JdbcTemplate jdbc;

    JdbcLotHoldStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LotHold> findByLot(UUID lotId) {
        return jdbc.query("select " + COLS + " from compliance.lot_hold where lot_id = ?", MAP, lotId).stream().findFirst();
    }

    @Override
    public void insert(LotHold h) {
        jdbc.update("insert into compliance.lot_hold(id, factory_id, lot_id, receipt_line_id, flag_codes, trace_id, status) "
                + "values (?, ?, ?, ?, ?, ?, 'OPEN') on conflict (lot_id) do nothing",
                h.id(), h.factoryId(), h.lotId(), h.receiptLineId(), h.flagCodes(), h.traceId());
    }

    @Override
    public void reopen(UUID lotId, UUID receiptLineId, String flagCodes, UUID traceId) {
        jdbc.update("update compliance.lot_hold set status = 'OPEN', receipt_line_id = ?, flag_codes = ?, trace_id = ?, "
                + "override_reason = null, overridden_by = null, overridden_at = null, "
                + "override_requested_by = null, override_requested_at = null where lot_id = ?",
                receiptLineId, flagCodes, traceId, lotId);
    }

    @Override
    public void requestOverride(UUID lotId, String reason, UUID by, Instant at) {
        jdbc.update("update compliance.lot_hold set override_reason = ?, override_requested_by = ?, override_requested_at = ? "
                + "where lot_id = ? and status = 'OPEN' and override_requested_by is null", reason, by, Timestamp.from(at), lotId);
    }

    @Override
    public void markOverridden(UUID lotId, String reason, UUID by, Instant at) {
        jdbc.update("update compliance.lot_hold set status = 'OVERRIDDEN', override_reason = ?, overridden_by = ?, overridden_at = ? "
                + "where lot_id = ? and status = 'OPEN'", reason, by, Timestamp.from(at), lotId);
    }

    @Override
    public List<LotHold> list(UUID factoryId, String status) {
        return jdbc.query("select " + COLS + " from compliance.lot_hold where factory_id = ? and (?::text is null or status = ?) "
                + "order by created_at desc", MAP, factoryId, status, status);
    }
}
