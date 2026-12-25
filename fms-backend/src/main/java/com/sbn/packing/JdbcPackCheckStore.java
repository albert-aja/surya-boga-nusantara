package com.sbn.packing;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPackCheckStore implements PackCheckStore {

    private static final String COLS = "id, factory_id, lot_id, item_id, check_type, trace_id, flag_codes, blocking, created_at";
    private static final RowMapper<PackCheck> MAP = (rs, n) -> new PackCheck(rs.getObject("id", UUID.class),
            rs.getObject("factory_id", UUID.class), rs.getObject("lot_id", UUID.class), rs.getObject("item_id", UUID.class),
            rs.getString("check_type"), rs.getObject("trace_id", UUID.class), rs.getString("flag_codes"),
            rs.getBoolean("blocking"), rs.getTimestamp("created_at").toInstant(), null);

    private final JdbcTemplate jdbc;

    JdbcPackCheckStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(PackCheck c, UUID by) {
        jdbc.update("insert into pack.pack_check(id, factory_id, lot_id, item_id, check_type, trace_id, flag_codes, blocking, created_by, created_at) "
                + "values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", c.id(), c.factoryId(), c.lotId(), c.itemId(), c.checkType(),
                c.traceId(), c.flagCodes(), c.blocking(), by, Timestamp.from(c.createdAt()));
    }

    @Override
    public Optional<UUID> recordedBy(UUID checkId) {
        return jdbc.queryForList("select created_by from pack.pack_check where id = ?", UUID.class, checkId)
                .stream().filter(java.util.Objects::nonNull).findFirst();
    }

    @Override
    public List<PackCheck> forLot(UUID lotId) {
        return jdbc.query("select " + COLS + " from pack.pack_check where lot_id = ? order by created_at, id", MAP, lotId);
    }

    @Override
    public Optional<PackCheck> latest(UUID lotId, String checkType) {
        return jdbc.query("select " + COLS + " from pack.pack_check where lot_id = ? and check_type = ? "
                + "order by created_at desc, id desc limit 1", MAP, lotId, checkType).stream().findFirst();
    }

    @Override
    public void sawLine(UUID checkId, long lineState) {
        jdbc.update("insert into pack.pack_check_line(check_id, line_state) values (?, ?)", checkId, lineState);
    }

    @Override
    public boolean outOfDate(UUID checkId, long lineState) {
        return jdbc.queryForObject("select count(*) from pack.pack_check_line where check_id = ? and line_state = ?", Integer.class, checkId, lineState) == 0;
    }
}
