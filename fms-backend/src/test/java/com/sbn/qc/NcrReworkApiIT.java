package com.sbn.qc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import org.springframework.transaction.support.TransactionTemplate;

@AutoConfigureMockMvc
@Import(TestDecoderConfig.class)
class NcrReworkApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired InventoryPostingService posting;
    @Autowired TransactionTemplate tx;

    private static final ObjectMapper JSON = new ObjectMapper();

    UUID fa, fb, whA, binA, itemId, lotUseAsIs, lotRework, lotScrap;
    User mgrA, mgrA2, mgrB, viewerA;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "ONCR" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LNCR" + tag);
        fa = UUID.randomUUID();
        fb = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FNA" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FB')", fb, org, le, "FNB" + tag);
        whA = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'W1')", whA, fa);
        binA = UUID.randomUUID();
        jdbc.update("insert into org.bin(id, warehouse_id, code) values (?, ?, 'B1')", binA, whA);

        itemId = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'Bearing', 'RAW_MATERIAL', 'PCS', true)",
                itemId, "NCR-" + tag);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), itemId, fa);

        lotUseAsIs = quarantinedLot("LOT-UAI-" + tag);
        lotRework = quarantinedLot("LOT-RWK-" + tag);
        lotScrap = quarantinedLot("LOT-SCR-" + tag);

        mgrA = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
        mgrA2 = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
        mgrB = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fb);
        viewerA = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
    }


    @Autowired com.sbn.inventory.LotStatusService lotStatuses;

    private String openNcr(User user, UUID factory, UUID lot, String disposition, int expected) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/qc/ncrs").header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"factoryId":"%s","itemId":"%s","lotId":"%s","qty":1,"title":"Hold me","disposition":"%s"}"""
                                .formatted(factory, itemId, lot, disposition)))
                .andExpect(status().is(expected))
                .andReturn();
        return expected == 201 ? JSON.readTree(res.getResponse().getContentAsString()).get("id").asText() : null;
    }

    private ApprovalSteps approvals() {
        return new ApprovalSteps(mvc, jdbc);
    }

    private String submittedNcr(UUID lot, String disposition) throws Exception {
        String ncr = openNcr(mgrA, fa, lot, disposition, 201);
        mvc.perform(post("/api/v1/qc/ncrs/{id}/submit", ncr).header("Authorization", mgrA.bearer())).andExpect(status().isOk());
        return ncr;
    }

    private String ncrStatus(String ncr) {
        return jdbc.queryForObject("select status from qc.ncr where id = ?::uuid", String.class, ncr);
    }

    @Test
    void theInboxApprovalAppliesTheDisposition() throws Exception {
        String ncr = submittedNcr(lotRework, "SCRAP");
        assertThat(approvals().requestStatus("NCR", ncr)).isEqualTo("PENDING");

        approvals().approveFromInbox("NCR", ncr, mgrA2);

        assertThat(ncrStatus(ncr)).isEqualTo("APPROVED");
        assertThat(lotStatus(lotRework)).isEqualTo("REJECTED");
    }

    @Test
    void aSecondManagerCancelsASubmittedNcrAndItsRequest() throws Exception {
        String ncr = submittedNcr(lotRework, "SCRAP");

        mvc.perform(post("/api/v1/qc/ncrs/{id}/cancel", ncr).header("Authorization", mgrA2.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"raised in error\"}"))
                .andExpect(status().isOk());
        assertThat(ncrStatus(ncr)).isEqualTo("CANCELLED");
        assertThat(approvals().requestStatus("NCR", ncr)).isEqualTo("CANCELLED");
    }

    @Test
    void cancellingTheRequestReopensTheNcr() throws Exception {
        String ncr = submittedNcr(lotRework, "SCRAP");

        approvals().cancel("NCR", ncr, mgrA);

        assertThat(ncrStatus(ncr)).isEqualTo("OPEN");
    }

    @Test
    void openNcrBlocksReleaseByAnyRoute() throws Exception {
        openNcr(mgrA, fa, lotRework, "REWORK", 201);
        var error = org.junit.jupiter.api.Assertions.assertThrows(com.sbn.platform.web.BusinessRuleException.class,
                () -> tx.executeWithoutResult(s -> lotStatuses.transitionStatus(lotRework, fa, "AVAILABLE", "TEST", UUID.randomUUID(), "x")));
        org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("non-conformance"));

    }

    @Test
    void anotherFactoryCannotRaiseNcrOnALotItDoesNotHold() throws Exception {
        openNcr(mgrB, fb, lotScrap, "SCRAP", 422);
    }

    @Test
    void repeatReceiptThatQuarantinesAnAvailableLotIsAudited() {
        String lotNo = "LOT-RPT-" + UUID.randomUUID().toString().substring(0, 8);
        UUID lot = receipt(lotNo, "AVAILABLE");
        receipt(lotNo, "QUARANTINE");
        Integer rows = jdbc.queryForObject(
                "select count(*) from audit.audit_log where entity_id = ? and action = 'LOT_STATUS_CHANGED'", Integer.class, lot);
        org.junit.jupiter.api.Assertions.assertEquals(1, rows);
    }

    private UUID receipt(String lotNo, String status) {
        return tx.execute(s -> posting.post(new PostingCommand(
                fa, whA, binA, itemId, InventoryClass.RAW, MovementKind.RECEIPT,
                BigDecimal.ONE, "PCS", new LotSpec(lotNo, null, null, null, status),
                null, "TEST_RECEIPT", UUID.randomUUID(), "1", UUID.randomUUID(), null)).lotId());
    }

    @Autowired com.sbn.inventory.ReservationService reservations;
    @Autowired com.sbn.engine.profile.ProcessProfileService profiles;

    private java.math.BigDecimal allocate() {
        UUID line = UUID.randomUUID();
        var res = tx.execute(s -> reservations.reserveAuto(fa, "TEST", UUID.randomUUID(),
                java.util.List.of(new com.sbn.inventory.ReservationService.AutoLine(line, itemId, new BigDecimal("100"))), whA, null));
        return res.reservedByLine().get(line);
    }

    private UUID availableLot(int daysLeft) {
        return tx.execute(s -> posting.post(new PostingCommand(
                fa, whA, binA, itemId, InventoryClass.RAW, MovementKind.RECEIPT, BigDecimal.ONE, "PCS",
                new LotSpec("LOT-AL-" + UUID.randomUUID().toString().substring(0, 8), null, null,
                        java.time.Instant.now().plus(java.time.Duration.ofDays(daysLeft)), "AVAILABLE"),
                null, "TEST_RECEIPT", UUID.randomUUID(), "1", UUID.randomUUID(), null)).lotId());
    }

    @Test
    void allocationSkipsHeldLotsAndLotsTooCloseToExpiry() throws Exception {
        UUID held = availableLot(100), shortDated = availableLot(3), good = availableLot(60);
        openNcr(mgrA, fa, held, "REWORK", 201);
        var profile = profiles.create(fa, "ALLOCATION_SHELF_LIFE", null, java.time.LocalDate.now(java.time.ZoneOffset.UTC),
                java.util.Map.of("minRemainingDays", 7));
        com.sbn.engine.profile.ProfileTestSupport.activate(profiles, profile.getId());

        var got = allocate();

        org.junit.jupiter.api.Assertions.assertEquals(0, got.compareTo(BigDecimal.ONE));
        org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(good), jdbc.queryForList(
                "select lot_id from inv.reservation where factory_id = ? and lot_id in (?, ?, ?)", UUID.class, fa, held, shortDated, good));

        for (var kind : java.util.List.of(MovementKind.ISSUE_TO_WO, MovementKind.CONSUME)) {
            var error = org.junit.jupiter.api.Assertions.assertThrows(com.sbn.platform.web.BusinessRuleException.class,
                    () -> tx.execute(s -> posting.post(new PostingCommand(fa, whA, binA, itemId, InventoryClass.RAW, kind,
                            BigDecimal.ONE.negate(), "PCS", new LotSpec(null, held, null, null, null),
                            null, "TEST_ISSUE", UUID.randomUUID(), "1", UUID.randomUUID(), null))));
            org.junit.jupiter.api.Assertions.assertEquals("LOT_ON_HOLD", error.code());
        }
    }

    private void submitAndApprove(String ncr) throws Exception {
        mvc.perform(post("/api/v1/qc/ncrs/{id}/submit", ncr).header("Authorization", mgrA.bearer())).andExpect(status().isOk());
        mvc.perform(post("/api/v1/qc/ncrs/{id}/approve", ncr).header("Authorization", mgrA2.bearer())).andExpect(status().isOk());
    }

    private String lotStatus(UUID lot) {
        return jdbc.queryForObject("select status from inv.lot where id = ?", String.class, lot);
    }

    private void issue(UUID lot, UUID wo) {
        tx.execute(s -> posting.post(new PostingCommand(fa, whA, binA, itemId, InventoryClass.RAW, MovementKind.ISSUE_TO_WO,
                BigDecimal.ONE.negate(), "PCS", new LotSpec(null, lot, null, null, null),
                null, "TEST_ISSUE", UUID.randomUUID(), "1", UUID.randomUUID(), wo)));
    }

    private void postNcr(String body, int expected) throws Exception {
        mvc.perform(post("/api/v1/qc/ncrs").header("Authorization", mgrA.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().is(expected));
    }

    @Test
    void anNcrAlwaysNamesTheLotItHolds() throws Exception {
        UUID lot = availableLot(100);
        String lotNo = jdbc.queryForObject("select lot_no from inv.lot where id = ?", String.class, lot);
        String byNo = "{\"factoryId\":\"%s\",\"itemId\":\"%s\",\"lotNo\":\"%s\",\"qty\":1,\"title\":\"t\",\"disposition\":\"SCRAP\"}";
        postNcr(byNo.formatted(fa, itemId, "NO-SUCH-LOT"), 422);
        postNcr("{\"factoryId\":\"%s\",\"itemId\":\"%s\",\"qty\":1,\"title\":\"t\",\"disposition\":\"SCRAP\"}".formatted(fa, itemId), 422);
        postNcr(byNo.formatted(fa, itemId, lotNo), 201);
        org.junit.jupiter.api.Assertions.assertThrows(com.sbn.platform.web.BusinessRuleException.class, () -> issue(lot, UUID.randomUUID()));
    }

    @Test
    void theLastOfSeveralDecisionsReleasesTheLot() throws Exception {
        String first = openNcr(mgrA, fa, lotUseAsIs, "USE_AS_IS", 201), second = openNcr(mgrA, fa, lotUseAsIs, "USE_AS_IS", 201);
        submitAndApprove(first);
        org.junit.jupiter.api.Assertions.assertEquals("QUARANTINE", lotStatus(lotUseAsIs));
        submitAndApprove(second);
        org.junit.jupiter.api.Assertions.assertEquals("AVAILABLE", lotStatus(lotUseAsIs));
    }

    @Test
    void oneAndTheSamePersonCannotLiftAHoldAndAReturnStaysOutOfProduction() throws Exception {
        String ncr = openNcr(mgrA, fa, availableLot(100), "SCRAP", 201);
        mvc.perform(post("/api/v1/qc/ncrs/{id}/cancel", ncr).header("Authorization", mgrA.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"raised by mistake\"}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/api/v1/qc/ncrs/{id}/cancel", ncr).header("Authorization", mgrA2.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"raised by mistake\"}"))
                .andExpect(status().isOk());
        UUID back = availableLot(100);
        submitAndApprove(openNcr(mgrA, fa, back, "RETURN_TO_SUPPLIER", 201));
        org.junit.jupiter.api.Assertions.assertEquals("QUARANTINE", lotStatus(back));
    }

    @Test
    void theReworkOrderCanUseTheQuarantinedLotButNothingElseCan() throws Exception {
        UUID lot = availableLot(100), reworkWo = UUID.randomUUID();
        String ncr = openNcr(mgrA, fa, lot, "REWORK", 201);
        submitAndApprove(ncr);
        jdbc.update("update qc.rework_request set status = 'IN_PROGRESS', wo_id = ? where lot_id = ?", reworkWo, lot);
        org.junit.jupiter.api.Assertions.assertThrows(com.sbn.platform.web.BusinessRuleException.class, () -> issue(lot, UUID.randomUUID()));
        issue(lot, reworkWo);
    }

    @Test
    void aFactoryThatUsedUpItsShareCanStillReportTheLot() throws Exception {
        UUID lot = availableLot(100);
        issue(lot, UUID.randomUUID());
        openNcr(mgrA, fa, lot, "SCRAP", 201);
    }

    @Test
    void aFinalInspectionDoesNotDoQasReleaseAndOutputAlwaysGetsAProductionDate() throws Exception {
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_required, qa_release_required) values (?, false, true)", itemId);
        User admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        UUID lot = tx.execute(s -> posting.post(new PostingCommand(fa, whA, binA, itemId, InventoryClass.FG, MovementKind.OUTPUT,
                BigDecimal.ONE, "PCS", new LotSpec("LOT-OUT-" + UUID.randomUUID().toString().substring(0, 8), null, null,
                java.time.Instant.now().plus(java.time.Duration.ofDays(30)), "QUARANTINE"),
                null, "WO_OUTPUT", UUID.randomUUID(), "1", UUID.randomUUID(), null)).lotId());
        org.junit.jupiter.api.Assertions.assertNotNull(
                jdbc.queryForObject("select manufactured_at from inv.lot where id = ?", java.sql.Timestamp.class, lot));

        String plan = JSON.readTree(mvc.perform(post("/api/v1/qc/plans").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"code":"QP-%s","name":"Final","appliesTo":"FINAL","itemId":"%s",
                                 "checklistItems":[{"seq":1,"description":"Clean","checkType":"PASS_FAIL","critical":false,"required":true}]}"""
                                .formatted(UUID.randomUUID().toString().substring(0, 6).toUpperCase(), itemId)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asText();
        mvc.perform(post("/api/v1/qc/plans/{id}/activate", plan).header("Authorization", admin.bearer())).andExpect(status().isOk());
        var insp = JSON.readTree(mvc.perform(post("/api/v1/qc/inspections").header("Authorization", mgrA.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON).content("""
                                {"factoryId":"%s","inspectionType":"FINAL","subjectType":"LOT","subjectId":"%s","itemId":"%s",
                                 "lotId":"%s","sampleQty":1,"uom":"PCS"}""".formatted(fa, lot, itemId, lot)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String inspId = insp.get("id").asText();
        mvc.perform(put("/api/v1/qc/inspections/{id}/results", inspId).header("Authorization", mgrA.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"results\":[{\"checklistItemId\":\"%s\",\"result\":\"PASS\"}]}"
                        .formatted(insp.get("checklist").get(0).get("checklistItemId").asText())))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/qc/inspections/{id}/complete", inspId).header("Authorization", mgrA.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"PASSED\"}"))
                .andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals("QUARANTINE", lotStatus(lot));
    }

    private UUID quarantinedLot(String lotNo) {
        return tx.execute(s -> posting.post(new PostingCommand(
                fa, whA, binA, itemId, InventoryClass.RAW, MovementKind.RECEIPT,
                BigDecimal.TEN, "PCS", new LotSpec(lotNo, null, null, null, "QUARANTINE"),
                null, "TEST_RECEIPT", UUID.randomUUID(), "1", UUID.randomUUID(), null)).lotId());
    }

    @Test
    void ncrFourEyesReworkAndLotDispositionsPlusCrossFactory404() throws Exception {
        // 1. Create NCR with USE_AS_IS -> submit -> self-approve rejected -> peer approve releases lot to AVAILABLE
        MvcResult uaiRes = mvc.perform(post("/api/v1/qc/ncrs")
                        .header("Authorization", mgrA.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "factoryId": "%s",
                                  "itemId": "%s",
                                  "lotId": "%s",
                                  "qty": 5,
                                  "title": "Minor cosmetic mark",
                                  "disposition": "USE_AS_IS"
                                }""".formatted(fa, itemId, lotUseAsIs)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn();
        String uaiId = JSON.readTree(uaiRes.getResponse().getContentAsString()).get("id").asText();

        MockMultipartFile file = new MockMultipartFile("file", "ncr-photo.jpg", "image/jpeg", "jpg".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/v1/qc/ncrs/{id}/attachments", uaiId)
                        .file(file)
                        .header("Authorization", mgrA.bearer()))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/qc/ncrs/{id}/submit", uaiId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // Approval notification sent to mgrA2
        mvc.perform(get("/api/v1/notifications").header("Authorization", mgrA2.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].type", hasItem("APPROVAL_WAITING")));

        // Self-approval blocked
        mvc.perform(post("/api/v1/qc/ncrs/{id}/approve", uaiId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FOUR_EYES_VIOLATION"));

        // Cross-factory access returns 404
        mvc.perform(get("/api/v1/qc/ncrs/{id}", uaiId).header("Authorization", mgrB.bearer()))
                .andExpect(status().isNotFound());

        // Peer approves USE_AS_IS -> lot becomes AVAILABLE
        mvc.perform(post("/api/v1/qc/ncrs/{id}/approve", uaiId)
                        .header("Authorization", mgrA2.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Within tolerance\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.lotStatus").value("AVAILABLE"));

        // 2. REWORK NCR -> auto-creates rework request -> cannot close until rework completed
        MvcResult rwkNcrRes = mvc.perform(post("/api/v1/qc/ncrs")
                        .header("Authorization", mgrA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "factoryId": "%s",
                                  "itemId": "%s",
                                  "lotId": "%s",
                                  "qty": 4,
                                  "title": "Deburr edge",
                                  "disposition": "REWORK"
                                }""".formatted(fa, itemId, lotRework)))
                .andExpect(status().isCreated())
                .andReturn();
        String rwkNcrId = JSON.readTree(rwkNcrRes.getResponse().getContentAsString()).get("id").asText();

        mvc.perform(post("/api/v1/qc/ncrs/{id}/submit", rwkNcrId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk());

        MvcResult rwkAppRes = mvc.perform(post("/api/v1/qc/ncrs/{id}/approve", rwkNcrId).header("Authorization", mgrA2.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reworks", hasSize(1)))
                .andReturn();
        String reworkId = JSON.readTree(rwkAppRes.getResponse().getContentAsString()).get("reworks").get(0).get("id").asText();

        // Closing NCR while rework is OPEN fails
        mvc.perform(post("/api/v1/qc/ncrs/{id}/close", rwkNcrId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REWORK_INCOMPLETE"));

        mvc.perform(post("/api/v1/qc/reworks/{id}/start", reworkId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(post("/api/v1/qc/reworks/{id}/complete", reworkId)
                        .header("Authorization", mgrA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completionNote\":\"Deburred\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mvc.perform(post("/api/v1/qc/ncrs/{id}/close", rwkNcrId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));

        // 3. SCRAP NCR -> lot transitions to REJECTED
        MvcResult scrapRes = mvc.perform(post("/api/v1/qc/ncrs")
                        .header("Authorization", mgrA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "factoryId": "%s",
                                  "itemId": "%s",
                                  "lotId": "%s",
                                  "qty": 2,
                                  "title": "Cracked",
                                  "disposition": "SCRAP"
                                }""".formatted(fa, itemId, lotScrap)))
                .andExpect(status().isCreated())
                .andReturn();
        String scrapId = JSON.readTree(scrapRes.getResponse().getContentAsString()).get("id").asText();
        mvc.perform(post("/api/v1/qc/ncrs/{id}/submit", scrapId).header("Authorization", mgrA.bearer()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/qc/ncrs/{id}/approve", scrapId).header("Authorization", mgrA2.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lotStatus").value("REJECTED"));

        assertThat(jdbc.queryForObject("select status from inv.lot where id = ?", String.class, lotScrap)).isEqualTo("REJECTED");

        mvc.perform(get("/api/v1/qc/ncrs").header("Authorization", viewerA.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Total-Count"))
                .andExpect(jsonPath("$", hasSize(3)));

        // viewerA cannot submit or approve
        mvc.perform(put("/api/v1/qc/ncrs/{id}", uaiId)
                        .header("Authorization", viewerA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qty\":1,\"title\":\"X\",\"disposition\":\"SCRAP\"}"))
                .andExpect(status().isForbidden());
    }
}
