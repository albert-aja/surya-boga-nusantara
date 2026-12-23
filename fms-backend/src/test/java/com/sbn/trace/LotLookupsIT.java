package com.sbn.trace;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.inventory.InventoryTraceQuery;
import com.sbn.platform.compliance.LotComplianceLookup;
import com.sbn.platform.qc.LotQcLookup;
import com.sbn.platform.trace.ReceiptLineagePort;
import com.sbn.support.PostgresIT;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Needs Docker (Testcontainers). */
class LotLookupsIT extends PostgresIT {

    @Autowired JdbcTemplate jdbc;
    @Autowired LotComplianceLookup compliance;
    @Autowired LotQcLookup qc;
    @Autowired ReceiptLineagePort receipts;
    @Autowired InventoryTraceQuery inventory;

    UUID fa, fb, wa, itemId, lotId;
    String tag;

    @BeforeEach
    void fixture() {
        tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OLL" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LLL" + tag);
        fa = UUID.randomUUID();
        fb = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FLA" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FB')", fb, org, le, "FLB" + tag);
        wa = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'WH 1')", wa, fa);
        itemId = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, status) values (?, ?, 'Flour', 'RAW_MATERIAL', 'KG', 'ACTIVE')",
                itemId, "RM-FL-" + tag);
        lotId = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no) values (?, ?, ?)", lotId, itemId, "LOT-" + tag);
    }

    @Test
    void holdsForFiltersByFactory() {
        jdbc.update("""
                insert into compliance.lot_hold(id, factory_id, lot_id, flag_codes, status)
                values (?, ?, ?, 'HALAL_CERT_MISSING,HALAL_CERT_EXPIRED', 'OPEN')""", UUID.randomUUID(), fa, lotId);
        var holds = compliance.holdsFor(lotId, Set.of(fa));
        assertThat(holds).hasSize(1);
        assertThat(holds.get(0).flagCodes()).containsExactly("HALAL_CERT_MISSING", "HALAL_CERT_EXPIRED");
        assertThat(holds.get(0).status()).isEqualTo("OPEN");
        assertThat(compliance.holdsFor(lotId, Set.of(fb))).isEmpty();
    }

    @Test
    void forItemDefaultsWhenNoRows() {
        assertThat(compliance.forItem(itemId)).isEqualTo(new LotComplianceLookup.ItemCompliance(false, false, null));
        jdbc.update("insert into compliance.item_compliance(item_id, halal_required) values (?, true)", itemId);
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_reg_no) values (?, 'MD 123')", itemId);
        assertThat(compliance.forItem(itemId)).isEqualTo(new LotComplianceLookup.ItemCompliance(true, false, "MD 123"));
    }

    @Test
    void inspectionsAndOpenRecallFindings() {
        UUID planId = UUID.randomUUID(), inspId = UUID.randomUUID();
        jdbc.update("""
                insert into qc.inspection_plan(id, code, name, applies_to, item_id, plan_version, status)
                values (?, ?, 'Final Check', 'FINAL', ?, 1, 'ACTIVE')""", planId, "QCP-" + tag, itemId);
        jdbc.update("""
                insert into qc.inspection(id, no, plan_id, plan_code, plan_version, inspection_type, factory_id, subject_type, subject_id, item_id, status, started_at, lot_id)
                values (?, ?, ?, ?, 1, 'FINAL', ?, 'LOT', ?, ?, 'FAILED', ?, ?)""",
                inspId, "INS-" + tag, planId, "QCP-" + tag, fa, lotId, itemId, Timestamp.from(Instant.now()), lotId);

        UUID recallId = UUID.randomUUID();
        jdbc.update("insert into qc.recall(id, no, factory_id, severity, reason) values (?, ?, ?, 'MAJOR', 'test')", recallId, "RCL-" + tag, fa);
        jdbc.update("""
                insert into qc.recall_finding(id, recall_id, factory_id, location_type, location_id, item_id, lot_id, status)
                values (?, ?, ?, 'WAREHOUSE', ?, ?, ?, 'QUARANTINED')""", UUID.randomUUID(), recallId, fa, wa, itemId, lotId);
        jdbc.update("""
                insert into qc.recall_finding(id, recall_id, factory_id, location_type, location_id, item_id, lot_id, status)
                values (?, ?, ?, 'WO', ?, ?, ?, 'CLEARED')""", UUID.randomUUID(), recallId, fa, UUID.randomUUID(), itemId, lotId);

        var inspections = qc.inspectionsFor(lotId, Set.of(fa));
        assertThat(inspections).hasSize(1);
        assertThat(inspections.get(0).status()).isEqualTo("FAILED");
        assertThat(inspections.get(0).no()).isEqualTo("INS-" + tag);
        assertThat(qc.inspectionsFor(lotId, Set.of(fb))).isEmpty();

        var findings = qc.openRecallFindingsFor(lotId, Set.of(fa));
        assertThat(findings).hasSize(1);
        assertThat(findings.get(0).status()).isEqualTo("QUARANTINED");
        assertThat(findings.get(0).recallNo()).isEqualTo("RCL-" + tag);
        assertThat(qc.openRecallFindingsFor(lotId, Set.of(fb))).isEmpty();
    }

    @Test
    void receiptLinesOfReturnsTheLinesWithTheirFactory() {
        UUID supplier = UUID.randomUUID(), receipt = UUID.randomUUID(), line = UUID.randomUUID();
        jdbc.update("insert into proc.supplier(id, code, name) values (?, ?, 'Acme')", supplier, "S" + tag);
        jdbc.update("insert into proc.goods_receipt(id, no, factory_id, warehouse_id, supplier_id, status, posted_at) values (?, ?, ?, ?, ?, 'POSTED', now())",
                receipt, "GRN-" + tag, fa, wa, supplier);
        jdbc.update("insert into proc.goods_receipt_line(id, receipt_id, line_no, item_id, qty, uom, lot_id) values (?, ?, 1, ?, 5, 'KG', ?)",
                line, receipt, itemId, lotId);
        assertThat(receipts.receiptLinesOf(lotId, Set.of(fa))).containsExactly(new ReceiptLineagePort.ReceiptLine(line, fa));
        assertThat(receipts.receiptLinesOf(lotId, Set.of(fb))).isEmpty();
    }

    @Test
    void lotHeaderReadsAllColumns() {
        Instant made = Instant.parse("2026-12-01T08:00:00Z"), exp = Instant.parse("2027-03-01T08:00:00Z");
        jdbc.update("update inv.lot set supplier_lot_no = 'SUP-9', manufactured_at = ?, expires_at = ?, origin = 'PRODUCTION', status = 'QUARANTINE' where id = ?",
                Timestamp.from(made), Timestamp.from(exp), lotId);
        var h = inventory.findLotHeader(lotId).orElseThrow();
        assertThat(h.id()).isEqualTo(lotId);
        assertThat(h.itemId()).isEqualTo(itemId);
        assertThat(h.lotNo()).isEqualTo("LOT-" + tag);
        assertThat(h.supplierLotNo()).isEqualTo("SUP-9");
        assertThat(h.manufacturedAt()).isEqualTo(made);
        assertThat(h.expiresAt()).isEqualTo(exp);
        assertThat(h.origin()).isEqualTo("PRODUCTION");
        assertThat(h.status()).isEqualTo("QUARANTINE");
        assertThat(inventory.findLotHeader(UUID.randomUUID())).isEmpty();
    }
}
