package com.sbn.coldchain;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReadingStore implements ReadingStore {

    private static final RowMapper<ZoneReading> MAP = (rs, n) -> new ZoneReading(rs.getObject("id", UUID.class),
            rs.getObject("warehouse_id", UUID.class), rs.getTimestamp("measured_at").toInstant(), rs.getBigDecimal("temp_c"));

    private final JdbcTemplate jdbc;

    JdbcReadingStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean exists(UUID warehouseId, Instant at) {
        Integer n = jdbc.queryForObject("select count(*) from cold.zone_reading where warehouse_id = ? and measured_at = ?",
                Integer.class, warehouseId, Timestamp.from(at));
        return n != null && n > 0;
    }

    @Override
    public UUID insert(UUID warehouseId, Instant at, BigDecimal tempC, String source, UUID by) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into cold.zone_reading(id, warehouse_id, measured_at, temp_c, source, recorded_by) values (?, ?, ?, ?, ?, ?)",
                id, warehouseId, Timestamp.from(at), tempC, source, by);
        return id;
    }

    @Override
    public List<ZoneReading> between(UUID warehouseId, Instant from, Instant to) {
        return jdbc.query("select id, warehouse_id, measured_at, temp_c from cold.zone_reading "
                + "where warehouse_id = ? and measured_at >= ? and measured_at <= ? order by measured_at",
                MAP, warehouseId, Timestamp.from(from), Timestamp.from(to));
    }

    @Override
    public List<ZoneReading> newest(UUID warehouseId, Instant from, Instant to, int limit) {
        List<ZoneReading> rows = new java.util.ArrayList<>(jdbc.query("select id, warehouse_id, measured_at, temp_c from cold.zone_reading "
                + "where warehouse_id = ? and measured_at >= ? and measured_at <= ? order by measured_at desc limit ?",
                MAP, warehouseId, Timestamp.from(from), Timestamp.from(to), limit));
        java.util.Collections.reverse(rows);
        return rows;
    }

    @Override
    public Optional<ZoneReading> latestAtOrBefore(UUID warehouseId, Instant at) {
        return jdbc.query("select id, warehouse_id, measured_at, temp_c from cold.zone_reading "
                + "where warehouse_id = ? and measured_at <= ? order by measured_at desc limit 1",
                MAP, warehouseId, Timestamp.from(at)).stream().findFirst();
    }
}
