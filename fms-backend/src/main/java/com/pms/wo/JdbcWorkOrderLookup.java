package com.pms.wo;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWorkOrderLookup implements WorkOrderLookup {

    private final JdbcTemplate jdbc;

    JdbcWorkOrderLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<WorkOrderRef> find(UUID woId) {
        List<WorkOrderRef> rows = jdbc.query("select id, factory_id, item_id, status from wo.work_order where id = ?",
                (rs, n) -> new WorkOrderRef(rs.getObject("id", UUID.class), rs.getObject("factory_id", UUID.class),
                        rs.getObject("item_id", UUID.class), rs.getString("status"), Set.of()), woId);
        if (rows.isEmpty()) return Optional.empty();
        Set<Integer> seqs = new HashSet<>(jdbc.queryForList("select seq from wo.wo_operation where wo_id = ?", Integer.class, woId));
        WorkOrderRef r = rows.get(0);
        return Optional.of(new WorkOrderRef(r.id(), r.factoryId(), r.itemId(), r.status(), seqs));
    }
}
