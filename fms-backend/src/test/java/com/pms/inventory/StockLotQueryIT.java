package com.pms.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.support.PostgresIT;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). Available lots per warehouse; the ledger-based firstStockInAt is not covered here. */
class StockLotQueryIT extends PostgresIT {

    @Autowired StockLotQuery query;
    @Autowired JdbcTemplate jdbc;

    private UUID lot(UUID item, String no, String status, String expires) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status, expires_at) values (?, ?, ?, 'PRODUCTION', ?, " + expires + ")", id, item, no, status);
        return id;
    }

    private void balance(UUID factory, UUID warehouse, UUID item, UUID lot, String bin, String qty) {
        jdbc.update("insert into inv.stock_balance(factory_id, warehouse_id, bin_key, item_id, lot_key, inventory_class, lot_id, qty_on_hand, qty_reserved) "
                + "values (?, ?, ?::uuid, ?, ?, 'FG', ?, ?::numeric, 0)", factory, warehouse, bin, item, lot, lot, qty);
    }

    @Test
    void returnsOnlyAvailableNonExpiredLotsWithStockInThatWarehouse() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID(), f = UUID.randomUUID(), w1 = UUID.randomUUID(), w2 = UUID.randomUUID(), item = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OS" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LS" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", f, org, le, "FS" + tag);
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'W')", w1, f);
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W2', 'W')", w2, f);
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'X', 'FINISHED_GOOD', 'PCS', true)", item, "SQ" + tag);
        String nilBin = "00000000-0000-0000-0000-000000000000";
        UUID a = lot(item, "A", "AVAILABLE", "now() + interval '30 days'");
        UUID b = lot(item, "B", "QUARANTINE", "now() + interval '30 days'");
        UUID c = lot(item, "C", "AVAILABLE", "now() + interval '30 days'");
        UUID d = lot(item, "D", "AVAILABLE", "now() + interval '30 days'");
        UUID e = lot(item, "E", "AVAILABLE", "now() - interval '1 day'");
        balance(f, w1, item, a, nilBin, "5");
        balance(f, w1, item, b, nilBin, "5");
        balance(f, w1, item, c, nilBin, "0");
        balance(f, w2, item, d, nilBin, "5");
        balance(f, w1, item, e, nilBin, "5");
        assertThat(query.availableLots(f, w1, item)).extracting(StockLotQuery.LotStock::lotNo).containsExactly("A");
        assertThat(query.availableLots(f, w2, item)).extracting(StockLotQuery.LotStock::lotNo).containsExactly("D");
        assertThat(query.availableLots(f, w1, item).get(0).firstStockInAt()).isNotNull();
    }
}
