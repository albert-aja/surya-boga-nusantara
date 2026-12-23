package com.sbn.wo;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRequirementLookup implements RequirementLookup {

    private final JdbcTemplate jdbc;

    JdbcRequirementLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Requirement> forWorkOrder(UUID woId) {
        return jdbc.query("select component_item_id, component_code, required_qty, uom from wo.wo_material_requirement "
                + "where wo_id = ? order by line_no", (rs, n) -> new Requirement(rs.getObject("component_item_id", UUID.class),
                rs.getString("component_code"), rs.getBigDecimal("required_qty"), rs.getString("uom")), woId);
    }
}
