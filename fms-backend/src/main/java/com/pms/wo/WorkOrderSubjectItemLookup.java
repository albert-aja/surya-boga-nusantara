package com.pms.wo;

import com.pms.platform.process.SubjectItemLookup;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class WorkOrderSubjectItemLookup implements SubjectItemLookup {

    private final JdbcTemplate jdbc;

    WorkOrderSubjectItemLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String subjectType() {
        return "WORK_ORDER";
    }

    @Override
    public Optional<UUID> itemOf(UUID subjectId) {
        return jdbc.queryForList("select item_id from wo.work_order where id = ?", UUID.class, subjectId).stream().findFirst();
    }
}
