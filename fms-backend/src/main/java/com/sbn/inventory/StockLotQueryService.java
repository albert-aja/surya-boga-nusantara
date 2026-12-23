package com.sbn.inventory;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class StockLotQueryService implements StockLotQuery {

    private final JdbcTemplate jdbc;

    StockLotQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<LotStock> availableLots(UUID factoryId, UUID warehouseId, UUID itemId) {
        return jdbc.query("""
                select b.lot_id, l.lot_no, l.manufactured_at, l.expires_at,
                       sum(b.qty_on_hand - b.qty_reserved) as available_base,
                       coalesce((select min(sl.occurred_at) from inv.stock_ledger sl
                                  where sl.lot_id = b.lot_id and sl.warehouse_id = b.warehouse_id and sl.qty_delta_base > 0),
                                l.created_at) as first_in
                  from inv.stock_balance b
                  join inv.lot l on l.id = b.lot_id
                 where b.factory_id = ? and b.warehouse_id = ? and b.item_id = ?
                   and b.inventory_class in ('FG', 'RAW', 'PACKAGING', 'WIP')
                   and l.status = 'AVAILABLE' and (l.expires_at is null or l.expires_at > now())
                 group by b.lot_id, b.warehouse_id, l.lot_no, l.manufactured_at, l.expires_at, l.created_at
                having sum(b.qty_on_hand - b.qty_reserved) > 0
                 order by l.lot_no""", (rs, n) -> new LotStock(rs.getObject("lot_id", UUID.class), rs.getString("lot_no"),
                        instant(rs.getTimestamp("manufactured_at")), instant(rs.getTimestamp("expires_at")),
                        rs.getBigDecimal("available_base"), instant(rs.getTimestamp("first_in"))),
                factoryId, warehouseId, itemId);
    }

    private static java.time.Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
