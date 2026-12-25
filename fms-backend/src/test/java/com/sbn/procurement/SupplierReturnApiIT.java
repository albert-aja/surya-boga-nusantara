package com.sbn.procurement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sbn.inventory.InventoryClass;
import com.sbn.inventory.InventoryPostingService;
import com.sbn.inventory.LotSpec;
import com.sbn.inventory.MovementKind;
import com.sbn.inventory.PostingCommand;
import com.sbn.support.ApprovalSteps;
import com.sbn.support.PostgresIT;
import com.sbn.support.TestDecoderConfig;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

@AutoConfigureMockMvc
@Import(TestDecoderConfig.class)
class SupplierReturnApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired InventoryPostingService posting;
    @Autowired TransactionTemplate tx;

    private static final ObjectMapper JSON = new ObjectMapper();

    UUID fa, fb, whA, binA, supplierId, itemId, lotId;
    User mgrA, mgrA2, mgrB, viewerA;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OSR" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LSR" + tag);
        fa = UUID.randomUUID();
        fb = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FSA" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FB')", fb, org, le, "FSB" + tag);
        whA = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'W1')", whA, fa);
        binA = UUID.randomUUID();
        jdbc.update("insert into org.bin(id, warehouse_id, code) values (?, ?, 'B1')", binA, whA);

        supplierId = UUID.randomUUID();
        jdbc.update("insert into proc.supplier(id, code, name, active) values (?, ?, 'Bad Supplier', true)", supplierId, "SUPR-" + tag);

        itemId = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'Pipe', 'RAW_MATERIAL', 'PCS', true)",
                itemId, "SRP-" + tag);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), itemId, fa);

        // Receive 10 PCS into QUARANTINE lot — must still be returnable to supplier!
        lotId = tx.execute(s -> posting.post(new PostingCommand(
                fa, whA, binA, itemId, InventoryClass.RAW, MovementKind.RECEIPT,
                BigDecimal.TEN, "PCS", new LotSpec("LOT-RET-" + tag, null, null, null, "QUARANTINE"),
                null, "TEST_RECEIPT", UUID.randomUUID(), "1", UUID.randomUUID(), null)).lotId());

        mgrA = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
        mgrA2 = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
        mgrB = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fb);
        viewerA = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
    }

    private ApprovalSteps approvals() {
        return new ApprovalSteps(mvc, jdbc);
    }

    private String createDraft() throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/supplier-returns")
                        .header("Authorization", mgrA.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"warehouseId":"%s","supplierId":"%s","reasonCode":"DEFECTIVE_LOT",
                                 "lines":[{"itemId":"%s","binId":"%s","lotId":"%s","qty":4,"uom":"PCS",
                                           "inventoryClass":"RAW","disposition":"RETURN"}]}"""
                                .formatted(whA, supplierId, itemId, binA, lotId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        return JSON.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String submitted() throws Exception {
        String id = createDraft();
        mvc.perform(post("/api/v1/supplier-returns/{id}/submit", id).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk());
        return id;
    }

    private void expectStatus(String id, String expected) throws Exception {
        mvc.perform(get("/api/v1/supplier-returns/{id}", id).header("Authorization", mgrA.bearer()))
                .andExpect(jsonPath("$.status").value(expected));
    }

    @Test
    void submitCreatesARequestAndTheInboxApprovesIt() throws Exception {
        String id = submitted();
        assertThat(approvals().requestStatus("SUPPLIER_RETURN", id)).isEqualTo("PENDING");

        approvals().approveFromInbox("SUPPLIER_RETURN", id, mgrA2);

        expectStatus(id, "APPROVED");
    }

    @Test
    void aReturnSubmittedBeforeTheEngineCanStillBeApproved() throws Exception {
        String id = submitted();
        approvals().forget("SUPPLIER_RETURN", id);

        mvc.perform(post("/api/v1/supplier-returns/{id}/approve", id).header("Authorization", mgrA2.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(approvals().requestStatus("SUPPLIER_RETURN", id)).isEqualTo("APPROVED");
    }

    @Test
    void anotherManagerCanCancelASubmittedReturn() throws Exception {
        String id = submitted();

        mvc.perform(post("/api/v1/supplier-returns/{id}/cancel", id).header("Authorization", mgrA2.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"no longer needed\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(approvals().requestStatus("SUPPLIER_RETURN", id)).isEqualTo("CANCELLED");
    }

    @Test
    void aWarehouseScopedApproverCannotApproveFromTheInbox() throws Exception {
        String id = submitted();
        User warehouseOnly = TestUsers.create(jdbc, "FACTORY_MANAGER", "WAREHOUSE", whA);
        UUID request = jdbc.queryForObject("select id from approval.request where doc_id = ?::uuid", UUID.class, id);

        mvc.perform(post("/api/v1/approvals/{id}/approve", request).header("Authorization", warehouseOnly.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());

        expectStatus(id, "SUBMITTED");
    }

    @Test
    void cancellingTheRequestPutsTheReturnBackToDraft() throws Exception {
        String id = submitted();

        approvals().cancel("SUPPLIER_RETURN", id, mgrA);

        expectStatus(id, "DRAFT");
    }

    @Test
    void supplierReturnApproveDispatchIdempotentAndScopeIsolation() throws Exception {
        String srtId = createDraft();

        // Cross-factory 404
        mvc.perform(get("/api/v1/supplier-returns/{id}", srtId).header("Authorization", mgrB.bearer()))
                .andExpect(status().isNotFound());

        // Submit -> notification -> four-eyes self-approval blocked -> peer approves
        mvc.perform(post("/api/v1/supplier-returns/{id}/submit", srtId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mvc.perform(get("/api/v1/notifications").header("Authorization", mgrA2.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].type", hasItem("APPROVAL_WAITING")));

        mvc.perform(post("/api/v1/supplier-returns/{id}/approve", srtId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FOUR_EYES_VIOLATION"));

        mvc.perform(post("/api/v1/supplier-returns/{id}/approve", srtId)
                        .header("Authorization", mgrA2.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"RMA approved\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // Dispatch with mandatory Idempotency-Key -> posts RETURN_TO_SUPPLIER (-4) even for QUARANTINE lot
        UUID dispatchKey = UUID.randomUUID();
        mvc.perform(post("/api/v1/supplier-returns/{id}/dispatch", srtId)
                        .header("Authorization", mgrA.bearer())
                        .header("Idempotency-Key", dispatchKey.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISPATCHED"))
                .andExpect(jsonPath("$.lines[0].ledgerId").isNotEmpty())
                .andExpect(jsonPath("$.duplicate").value(false));

        // Replay returns duplicate = true
        mvc.perform(post("/api/v1/supplier-returns/{id}/dispatch", srtId)
                        .header("Authorization", mgrA.bearer())
                        .header("Idempotency-Key", dispatchKey.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duplicate").value(true));

        BigDecimal balance = jdbc.queryForObject(
                "select qty_on_hand from inv.stock_balance where warehouse_id = ? and item_id = ? and lot_id = ?",
                BigDecimal.class, whA, itemId, lotId);
        assertThat(balance).isEqualByComparingTo("6");

        String ledgerKind = jdbc.queryForObject(
                "select movement_kind from inv.stock_ledger where source_doc_type = 'SUPPLIER_RETURN' and source_doc_id = ?",
                String.class, UUID.fromString(srtId));
        assertThat(ledgerKind).isEqualTo("RETURN_TO_SUPPLIER");

        // Close
        mvc.perform(post("/api/v1/supplier-returns/{id}/close", srtId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        mvc.perform(get("/api/v1/supplier-returns").header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Total-Count"))
                .andExpect(jsonPath("$", hasSize(1)));
    }
}
