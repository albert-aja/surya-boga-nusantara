package com.pms.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.support.PostgresIT;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). Which factories hold stock of a lot. */
class LotQueryFactoriesIT extends PostgresIT {

    @Autowired LotQuery lots;
    @Autowired JdbcTemplate jdbc;

    private UUID factory(String tag) {
        UUID org = UUID.randomUUID(), le = UUID.randomUUID(), f = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OL" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LL" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", f, org, le, "FL" + tag);
        return f;
    }

    private UUID warehouse(UUID factory, String code) {
        UUID w = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, ?, 'W')", w, factory, code);
        return w;
    }

    private void balance(UUID factory, UUID warehouse, UUID item, UUID lot, String qty) {
        jdbc.update("insert into inv.stock_balance(factory_id, warehouse_id, bin_key, item_id, lot_key, inventory_class, lot_id, qty_on_hand, qty_reserved) "
                + "values (?, ?, '00000000-0000-0000-0000-000000000000', ?, ?, 'FG', ?, ?::numeric, 0)", factory, warehouse, item, lot, lot, qty);
    }

    @Test
    void reportsFactoriesWithPositiveStockOnly() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID a = factory("A" + tag), b = factory("B" + tag);
        UUID wa = warehouse(a, "W1"), wb = warehouse(b, "W1");
        UUID item = UUID.randomUUID(), lot = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'X', 'FINISHED_GOOD', 'PCS', true)", item, "LQ" + tag);
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status) values (?, ?, 'L1', 'PRODUCTION', 'AVAILABLE')", lot, item);
        balance(a, wa, item, lot, "5");
        assertThat(lots.factoriesHolding(lot)).isEqualTo(Set.of(a));
        balance(b, wb, item, lot, "0");
        assertThat(lots.factoriesHolding(lot)).isEqualTo(Set.of(a));
        jdbc.update("update inv.stock_balance set qty_on_hand = 2 where factory_id = ?", b);
        assertThat(lots.factoriesHolding(lot)).isEqualTo(Set.of(a, b));
        assertThat(lots.factoriesHolding(UUID.randomUUID())).isEmpty();
    }
}
