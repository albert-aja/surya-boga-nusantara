package com.sbn.inventory;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class LotQueryService implements LotQuery {

    private final JdbcTemplate jdbc;

    LotQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LotInfo> find(UUID lotId) {
        return jdbc.query("select id, item_id, lot_no, expires_at, status, manufactured_at from inv.lot where id = ?",
                (rs, n) -> new LotInfo(
                        rs.getObject("id", UUID.class),
                        rs.getObject("item_id", UUID.class),
                        rs.getString("lot_no"),
                        rs.getTimestamp("expires_at") == null ? null : rs.getTimestamp("expires_at").toInstant(),
                        rs.getString("status"),
                        rs.getTimestamp("manufactured_at") == null ? null : rs.getTimestamp("manufactured_at").toInstant()),
                lotId).stream().findFirst();
    }

    @Override
    public Optional<LotInfo> findByItemAndNo(UUID itemId, String lotNo) {
        return jdbc.queryForList("select id from inv.lot where item_id = ? and lot_no = ?", UUID.class, itemId, lotNo)
                .stream().findFirst().flatMap(this::find);
    }

    @Override
    public Set<UUID> factoriesEverHolding(UUID lotId) {
        return new LinkedHashSet<>(jdbc.queryForList(
                "select distinct factory_id from inv.stock_ledger where lot_id = ?", UUID.class, lotId));
    }

    @Override
    public Set<UUID> factoriesHolding(UUID lotId) {
        return new LinkedHashSet<>(jdbc.queryForList(
                "select distinct factory_id from inv.stock_balance where lot_id = ? and qty_on_hand > 0 "
                        + "and inventory_class in ('RAW', 'WIP', 'FG', 'PACKAGING')", UUID.class, lotId));
    }
}
