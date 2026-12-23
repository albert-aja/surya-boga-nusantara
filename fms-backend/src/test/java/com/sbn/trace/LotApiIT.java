package com.sbn.trace;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.engine.profile.ProcessProfile;
import com.sbn.engine.profile.ProcessProfileService;
import com.sbn.engine.profile.ProfileTestSupport;
import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Needs Docker (Testcontainers). */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class LotApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcessProfileService profiles;

    UUID fa, fb, wa, wb, itemId, lotId;
    User admin, viewerA, nobody;
    String tag;

    @BeforeEach
    void fixture() {
        tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OLA" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LLA" + tag);
        fa = UUID.randomUUID();
        fb = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FAA" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FB')", fb, org, le, "FAB" + tag);
        wa = UUID.randomUUID();
        wb = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'WH A')", wa, fa);
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'WH B')", wb, fb);
        itemId = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, status) values (?, ?, 'Flour', 'RAW_MATERIAL', 'KG', 'ACTIVE')",
                itemId, "RM-LA-" + tag);
        lotId = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no) values (?, ?, ?)", lotId, itemId, "LOT-" + tag);

        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewerA = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
        jdbc.update("insert into iam.role(id, code, name, system_role) values (?, ?, 'No perms', false)", UUID.randomUUID(), "NOP_" + tag);
        nobody = TestUsers.create(jdbc, "NOP_" + tag, "FACTORY", fa);

        ProcessProfile p = profiles.create(fa, "BRINE", null, LocalDate.now().minusDays(1), Map.of("saltMinPct", 2.0));
        ProfileTestSupport.activate(profiles, p.getId());
    }

    private void stock(UUID factory, UUID warehouse, UUID lot, String qty) {
        jdbc.update("""
                insert into inv.stock_balance(factory_id, warehouse_id, bin_key, item_id, lot_key, lot_id, inventory_class, qty_on_hand)
                values (?, ?, '00000000-0000-0000-0000-000000000000', ?, ?, ?, 'RAW', ?::numeric)""", factory, warehouse, itemId, lot, lot, qty);
    }

    private void brine(User by, UUID subject, String subjectType, String input) throws Exception {
        mvc.perform(post("/api/v1/process/rule-checks").header("Authorization", by.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"factoryId":"%s","ruleCode":"BRINE","subjectType":"%s","subjectId":"%s","deviceTime":"%s","input":%s}"""
                                .formatted(fa, subjectType, subject, Instant.now(), input)))
                .andExpect(status().isCreated());
    }

    private static final String FAILING = "{\"saltMassKg\":1.9,\"waterMassKg\":90,\"productWaterMassKg\":8}";
    private static final String PASSING = "{\"saltMassKg\":10,\"waterMassKg\":90,\"productWaterMassKg\":0}";

    @Test
    void unknownLotIs404() throws Exception {
        mvc.perform(get("/api/v1/lots/{id}", UUID.randomUUID()).header("Authorization", admin.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void freshReceiptLotHasEmptySections() throws Exception {
        stock(fa, wa, lotId, "5");
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.header.lotNo").value("LOT-" + tag))
                .andExpect(jsonPath("$.header.itemCode").value("RM-LA-" + tag))
                .andExpect(jsonPath("$.header.itemName").value("Flour"))
                .andExpect(jsonPath("$.compliance.halalRequired").value(false))
                .andExpect(jsonPath("$.openFlags.length()").value(0))
                .andExpect(jsonPath("$.holds.length()").value(0))
                .andExpect(jsonPath("$.producedBy.length()").value(0))
                .andExpect(jsonPath("$.stock.length()").value(1))
                .andExpect(jsonPath("$.stock[0].qty").value(5));
        mvc.perform(get("/api/v1/lots/{id}/checks", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void openFlagsComeFromTheLatestRun() throws Exception {
        stock(fa, wa, lotId, "5");
        brine(admin, lotId, "LOT", FAILING);
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(jsonPath("$.openFlags[0].code").value("UNDER_SALTED_SPOILAGE_RISK"))
                .andExpect(jsonPath("$.openFlags[0].severity").value("BLOCK"));
        Thread.sleep(25);
        brine(admin, lotId, "LOT", PASSING);
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(jsonPath("$.openFlags.length()").value(0));
        mvc.perform(get("/api/v1/lots/{id}/checks", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].flags.length()").value(0))
                .andExpect(jsonPath("$[1].flags[0].code").value("UNDER_SALTED_SPOILAGE_RISK"))
                .andExpect(jsonPath("$[0].ruleCode").value("BRINE"))
                .andExpect(jsonPath("$[0].subjectType").value("LOT"));
    }

    @Test
    void holdsListKindsAndOverridable() throws Exception {
        stock(fa, wa, lotId, "5");
        jdbc.update("update inv.lot set status = 'QUARANTINE' where id = ?", lotId);
        jdbc.update("insert into compliance.lot_hold(id, factory_id, lot_id, flag_codes, status) values (?, ?, ?, 'HALAL_CERT_MISSING', 'OPEN')",
                UUID.randomUUID(), fa, lotId);
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.holds.length()").value(2))
                .andExpect(jsonPath("$.holds[?(@.kind=='COMPLIANCE')].overridable").value(true))
                .andExpect(jsonPath("$.holds[?(@.kind=='COMPLIANCE')].codes[0]").value("HALAL_CERT_MISSING"))
                .andExpect(jsonPath("$.holds[?(@.kind=='LOT_STATUS')].overridable").value(false))
                .andExpect(jsonPath("$.holds[?(@.kind=='LOT_STATUS')].status").value("QUARANTINE"));
    }

    @Test
    void overriddenComplianceHoldIsNotListed() throws Exception {
        jdbc.update("insert into compliance.lot_hold(id, factory_id, lot_id, flag_codes, status) values (?, ?, ?, 'HALAL_CERT_MISSING', 'OVERRIDDEN')",
                UUID.randomUUID(), fa, lotId);
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(jsonPath("$.holds.length()").value(0));
    }

    @Test
    void hiddenFactoryDataIsFiltered() throws Exception {
        stock(fa, wa, lotId, "5");
        stock(fb, wb, lotId, "7");
        jdbc.update("insert into compliance.lot_hold(id, factory_id, lot_id, flag_codes, status) values (?, ?, ?, 'HALAL_CERT_EXPIRED', 'OPEN')",
                UUID.randomUUID(), fb, lotId);
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.header.lotNo").value("LOT-" + tag))
                .andExpect(jsonPath("$.stock.length()").value(1))
                .andExpect(jsonPath("$.stock[0].factoryId").value(fa.toString()))
                .andExpect(jsonPath("$.holds.length()").value(0));
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.stock.length()").value(2))
                .andExpect(jsonPath("$.holds.length()").value(1));
    }

    @Test
    void producingWorkOrderChecksAreIncluded() throws Exception {
        UUID inputLot = UUID.randomUUID(), woId = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no) values (?, ?, ?)", inputLot, itemId, "IN-" + tag);
        jdbc.update("""
                insert into wo.work_order(id, no, factory_id, item_id, item_code, item_name, planned_qty, uom, planned_base_qty, status, planned_start, planned_end, completed_base_qty)
                values (?, ?, ?, ?, ?, 'Dough', 10, 'KG', 10, 'COMPLETED', ?, ?, 10)""",
                woId, "WO-" + tag, fa, itemId, "RM-LA-" + tag, java.sql.Date.valueOf(LocalDate.now()), java.sql.Date.valueOf(LocalDate.now()));
        UUID reqId = UUID.randomUUID();
        jdbc.update("""
                insert into wo.wo_material_requirement(id, wo_id, line_no, component_item_id, component_code, component_name, required_qty, uom, issue_method)
                values (?, ?, 1, ?, ?, 'Flour', 10, 'KG', 'MANUAL')""", reqId, woId, itemId, "RM-LA-" + tag);
        jdbc.update("""
                insert into wo.wo_movement(id, wo_id, kind, requirement_id, batch_id, line_idx, doc_no, item_id, item_code, qty, uom, qty_base, recorded_at, lot_id)
                values (?, ?, 'ISSUE', ?, ?, 1, 'ISS-1', ?, ?, 10, 'KG', 10, ?, ?)""",
                UUID.randomUUID(), woId, reqId, UUID.randomUUID(), itemId, "RM-LA-" + tag, Timestamp.from(Instant.now()), inputLot);
        jdbc.update("""
                insert into wo.wo_movement(id, wo_id, kind, batch_id, line_idx, doc_no, item_id, item_code, qty, uom, qty_base, recorded_at, lot_id)
                values (?, ?, 'OUTPUT', ?, 1, 'OUT-1', ?, ?, 10, 'KG', 10, ?, ?)""",
                UUID.randomUUID(), woId, UUID.randomUUID(), itemId, "RM-LA-" + tag, Timestamp.from(Instant.now()), lotId);
        brine(admin, woId, "WORK_ORDER", FAILING);

        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.producedBy.length()").value(1))
                .andExpect(jsonPath("$.producedBy[0].woNo").value("WO-" + tag))
                .andExpect(jsonPath("$.openFlags[0].code").value("UNDER_SALTED_SPOILAGE_RISK"))
                .andExpect(jsonPath("$.openFlags[0].subjectType").value("WORK_ORDER"));
        mvc.perform(get("/api/v1/lots/{id}/checks", lotId).header("Authorization", viewerA.bearer()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].subjectType").value("WORK_ORDER"));
    }

    @Test
    void withoutTraceViewIs403() throws Exception {
        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", nobody.bearer())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/lots/{id}/checks", lotId).header("Authorization", nobody.bearer())).andExpect(status().isForbidden());
    }

    @Test
    void checksRunInTheReceivingFactoryAreFoundAfterTheLotMoved() throws Exception {
        UUID supplier = UUID.randomUUID(), receipt = UUID.randomUUID();
        jdbc.update("insert into proc.supplier(id, code, name) values (?, ?, 'Acme')", supplier, "S" + tag);
        jdbc.update("insert into proc.goods_receipt(id, no, factory_id, warehouse_id, supplier_id, status, posted_at) values (?, ?, ?, ?, ?, 'POSTED', now())",
                receipt, "GRN-" + tag, fa, wa, supplier);
        jdbc.update("insert into proc.goods_receipt_line(id, receipt_id, line_no, item_id, qty, uom, lot_id) values (?, ?, 1, ?, 5, 'KG', ?)",
                UUID.randomUUID(), receipt, itemId, lotId);
        // The lot was received in A, but all its stock is now in B; the check was run in A.
        stock(fb, wb, lotId, "5");
        brine(admin, lotId, "LOT", FAILING);

        mvc.perform(get("/api/v1/lots/{id}", lotId).header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openFlags[0].code").value("UNDER_SALTED_SPOILAGE_RISK"));
        mvc.perform(get("/api/v1/lots/{id}/checks", lotId).header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.length()").value(1));
    }
}
