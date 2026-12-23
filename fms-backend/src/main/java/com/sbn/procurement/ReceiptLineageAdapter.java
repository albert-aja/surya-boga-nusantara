package com.sbn.procurement;

import com.sbn.platform.trace.ReceiptLineagePort;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Receipt lineage: posted goods-receipt lines that created or topped up a lot. */
@Service
@Transactional(readOnly = true)
class ReceiptLineageAdapter implements ReceiptLineagePort {

    private final NamedParameterJdbcTemplate jdbc;

    ReceiptLineageAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ReceiptSource> sourcesOf(Collection<UUID> lotIds, java.util.Set<UUID> visibleFactories) {
        if (lotIds == null || lotIds.isEmpty() || visibleFactories == null || visibleFactories.isEmpty()) return List.of();
        return jdbc.query("""
                select l.lot_id, g.id as receipt_id, g.no as receipt_no, g.supplier_id, g.posted_at
                  from proc.goods_receipt_line l
                  join proc.goods_receipt g on g.id = l.receipt_id
                 where l.lot_id in (:ids) and g.status = 'POSTED' and g.factory_id in (:factories)
                 order by g.posted_at, g.no""", new MapSqlParameterSource("ids", lotIds).addValue("factories", visibleFactories),
                (rs, n) -> new ReceiptSource(rs.getObject("lot_id", UUID.class), rs.getObject("receipt_id", UUID.class),
                        rs.getString("receipt_no"), rs.getObject("supplier_id", UUID.class),
                        rs.getTimestamp("posted_at") == null ? null : rs.getTimestamp("posted_at").toInstant()));
    }

    @Override
    public List<ReceiptLine> receiptLinesOf(UUID lotId, java.util.Set<UUID> visibleFactories) {
        if (lotId == null || visibleFactories == null || visibleFactories.isEmpty()) return List.of();
        return jdbc.query("""
                select l.id, g.factory_id
                  from proc.goods_receipt_line l
                  join proc.goods_receipt g on g.id = l.receipt_id
                 where l.lot_id = :lot and g.status = 'POSTED' and g.factory_id in (:factories)
                 order by g.posted_at, l.line_no""",
                new MapSqlParameterSource("lot", lotId).addValue("factories", visibleFactories),
                (rs, n) -> new ReceiptLine(rs.getObject("id", UUID.class), rs.getObject("factory_id", UUID.class)));
    }

    @Override
    public List<UUID> lotsReceivedFrom(UUID supplierId, Instant from, Instant to) {
        return jdbc.queryForList("""
                select distinct l.lot_id
                  from proc.goods_receipt_line l
                  join proc.goods_receipt g on g.id = l.receipt_id
                 where g.supplier_id = :supplier and g.status = 'POSTED' and l.lot_id is not null
                   and g.posted_at >= :from and g.posted_at <= :to""",
                new MapSqlParameterSource("supplier", supplierId).addValue("from", Timestamp.from(from)).addValue("to", Timestamp.from(to)),
                UUID.class);
    }
}
