package com.pms.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.support.PostgresIT;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). Batch lot lookup. */
class InventoryTraceQueryLotsIT extends PostgresIT {

    @Autowired InventoryTraceQuery trace;
    @Autowired JdbcTemplate jdbc;

    @Test
    void returnsKnownLotsAndSkipsUnknownIds() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID item = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'X', 'FINISHED_GOOD', 'PCS', true)", item, "TQ" + tag);
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status) values (?, ?, 'L-A', 'PRODUCTION', 'AVAILABLE')", a, item);
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status) values (?, ?, 'L-B', 'RECEIPT', 'QUARANTINE')", b, item);
        assertThat(trace.findLotsByIds(List.of(a, b, UUID.randomUUID()))).extracting(InventoryTraceQuery.LotRef::lotNo).containsExactly("L-A", "L-B");
        assertThat(trace.findLotsByIds(List.of())).isEmpty();
        assertThat(trace.findLotsByIds(null)).isEmpty();
    }
}
