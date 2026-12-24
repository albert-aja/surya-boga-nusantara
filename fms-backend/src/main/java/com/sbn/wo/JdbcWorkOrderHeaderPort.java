package com.sbn.wo;

import com.sbn.platform.packaging.WorkOrderHeaderPort;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWorkOrderHeaderPort implements WorkOrderHeaderPort {

    private final JdbcTemplate jdbc;

    JdbcWorkOrderHeaderPort(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Header> find(UUID woId) {
        return jdbc.query("select factory_id, item_id, status from wo.work_order where id = ?",
                (rs, n) -> new Header(rs.getObject("factory_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("status")), woId)
                .stream().findFirst();
    }

    @Override
    public Set<UUID> producingFactories(UUID lotId) {
        return new HashSet<>(jdbc.queryForList("""
                select distinct w.factory_id from wo.wo_movement m join wo.work_order w on w.id = m.wo_id
                 where m.kind = 'OUTPUT' and m.lot_id = ?""", UUID.class, lotId));
    }

    @Override
    public List<UUID> producingWorkOrders(UUID lotId) {
        return jdbc.queryForList("select wo_id from wo.wo_movement where kind = 'OUTPUT' and lot_id = ? group by wo_id order by min(recorded_at)",
                UUID.class, lotId);
    }

    @Override
    public Set<UUID> netIssuedLots(UUID woId) {
        return new HashSet<>(jdbc.queryForList("""
                select lot_id from wo.wo_movement where wo_id = ? and kind in ('ISSUE', 'RETURN') and lot_id is not null
                 group by lot_id having sum(case when kind = 'ISSUE' then qty_base else -qty_base end) > 0""", UUID.class, woId));
    }

    @Override
    public Optional<Instant> lastLineChange(UUID lotId) {
        var at = jdbc.queryForObject("""
                select max(recorded_at) from wo.wo_movement
                 where (kind = 'OUTPUT' and lot_id = ?)
                    or (kind = 'ISSUE' and wo_id in (select wo_id from wo.wo_movement where kind = 'OUTPUT' and lot_id = ?))""",
                java.sql.Timestamp.class, lotId, lotId);
        return Optional.ofNullable(at).map(java.sql.Timestamp::toInstant);
    }
}
