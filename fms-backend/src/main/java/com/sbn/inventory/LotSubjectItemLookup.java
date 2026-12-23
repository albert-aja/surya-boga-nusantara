package com.sbn.inventory;

import com.sbn.platform.process.SubjectItemLookup;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class LotSubjectItemLookup implements SubjectItemLookup {

    private final JdbcTemplate jdbc;

    LotSubjectItemLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String subjectType() {
        return "LOT";
    }

    @Override
    public Optional<UUID> itemOf(UUID subjectId) {
        return jdbc.queryForList("select item_id from inv.lot where id = ?", UUID.class, subjectId).stream().findFirst();
    }
}
