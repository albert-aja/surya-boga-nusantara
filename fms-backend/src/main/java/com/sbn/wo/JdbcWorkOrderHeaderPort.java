package com.sbn.wo;

import com.sbn.platform.packaging.WorkOrderHeaderPort;
import java.util.Optional;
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
}
