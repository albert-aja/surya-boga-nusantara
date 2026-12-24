package com.sbn.wo;

import com.sbn.platform.packaging.WorkOrderHeaderPort;
import java.util.HashSet;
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
}
