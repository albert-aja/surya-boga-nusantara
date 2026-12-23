package com.sbn.procurement;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.platform.trace.ReceiptLineagePort;
import com.sbn.support.PostgresIT;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). Fixture columns come from ProcurementSchemaIT; not run against a database yet. */
class ReceiptLineageAdapterIT extends PostgresIT {

    @Autowired ReceiptLineagePort port;
    @Autowired JdbcTemplate jdbc;

    @Test
    void onlyPostedReceiptsAreSources() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID(), f = UUID.randomUUID(), supplier = UUID.randomUUID(), item = UUID.randomUUID();
        UUID posted = UUID.randomUUID(), draft = UUID.randomUUID(), lotPosted = UUID.randomUUID(), lotDraft = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OR" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LR" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", f, org, le, "FR" + tag);
        jdbc.update("insert into proc.supplier(id, code, name, active) values (?, ?, 'S', true)", supplier, "SR" + tag);
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'X', 'RAW_MATERIAL', 'KG', true)", item, "RL" + tag);
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status) values (?, ?, 'LP', 'RECEIPT', 'AVAILABLE')", lotPosted, item);
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin, status) values (?, ?, 'LD', 'RECEIPT', 'AVAILABLE')", lotDraft, item);
        jdbc.update("insert into proc.goods_receipt(id, no, factory_id, warehouse_id, supplier_id, status, posted_at) values (?, ?, ?, ?, ?, 'POSTED', now())", posted, "GRN-P" + tag, f, UUID.randomUUID(), supplier);
        jdbc.update("insert into proc.goods_receipt(id, no, factory_id, warehouse_id, supplier_id, status) values (?, ?, ?, ?, ?, 'DRAFT')", draft, "GRN-D" + tag, f, UUID.randomUUID(), supplier);
        jdbc.update("insert into proc.goods_receipt_line(id, receipt_id, line_no, item_id, qty, uom, inventory_class, lot_id) values (?, ?, 1, ?, 5, 'KG', 'RAW', ?)", UUID.randomUUID(), posted, item, lotPosted);
        jdbc.update("insert into proc.goods_receipt_line(id, receipt_id, line_no, item_id, qty, uom, inventory_class, lot_id) values (?, ?, 1, ?, 5, 'KG', 'RAW', ?)", UUID.randomUUID(), draft, item, lotDraft);
        assertThat(port.sourcesOf(List.of(lotPosted, lotDraft), java.util.Set.of(f))).extracting(ReceiptLineagePort.ReceiptSource::lotId).containsExactly(lotPosted);
        assertThat(port.sourcesOf(List.of(lotPosted), java.util.Set.of(UUID.randomUUID()))).isEmpty();
        assertThat(port.lotsReceivedFrom(supplier, Instant.now().minusSeconds(3600), Instant.now().plusSeconds(3600))).containsExactly(lotPosted);
    }
}
