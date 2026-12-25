package com.sbn.packaging;

import static com.sbn.packaging.PackagingFixtures.LOKA_CONTENT;
import static com.sbn.packaging.PackagingFixtures.LOKA_EXPORT_CONTENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.inventory.InventoryClass;
import com.sbn.inventory.InventoryPostingService;
import com.sbn.inventory.LotSpec;
import com.sbn.inventory.MovementKind;
import com.sbn.inventory.PostingCommand;
import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Printed packaging made in-house: an ordinary work order whose output is a PACKAGING item. */
/** A factory with printed packaging, a finished good and the helpers to run packaging work orders against them. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
abstract class PackingRunFixtures extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired InventoryPostingService posting;
    @Autowired TransactionTemplate tx;

    UUID fa, fb, whA, film, raw, fg;
    User admin, checker;
    String codeA, codeB;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OCW" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LCW" + tag);
        fa = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", fa, org, le, "FCW" + tag);
        fb = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", fb, org, le, "FCX" + tag);
        codeA = letters();
        codeB = letters();
        whA = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'WA', 'W')", whA, fa);
        film = item("PACKAGING");
        raw = item("RAW_MATERIAL");
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        checker = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        fg = item("FINISHED_GOOD");
        jdbc.update("update item.item set gtin = ? where id = ?", PackagingFixtures.gtin(Math.abs(tag.hashCode()) % 1_000_000 + 1_000_000), fg);
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_reg_no) values (?, 'BPOM RI MD 000000000001')", fg);
    }

    /** A plant code that does not clash with another test run. */
    static String letters() {
        StringBuilder out = new StringBuilder("K");
        for (char c : UUID.randomUUID().toString().replace("-", "").substring(0, 7).toCharArray()) out.append((char) ('A' + Character.digit(c, 16)));
        return out.toString();
    }

    UUID item(String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'Conv item', ?, 'PCS', true)",
                id, "C" + id.toString().substring(0, 10).toUpperCase(), kind);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), id, fa);
        return id;
    }

    ResultActions send(MockHttpServletRequestBuilder req, User by, String body) throws Exception {
        req.header("Authorization", by.bearer());
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(req);
    }

    void approvedBom(UUID item) {
        UUID bom = UUID.randomUUID(), version = UUID.randomUUID();
        jdbc.update("insert into bom.bom(id, item_id) values (?, ?)", bom, item);
        jdbc.update("insert into bom.bom_version(id, bom_id, version_no, base_qty, base_uom, yield_pct) values (?, ?, 1, 1, 'PCS', 100)", version, bom);
        jdbc.update("insert into bom.bom_line(bom_version_id, line_no, component_item_id, qty_per_base, uom, scrap_pct) values (?, 1, ?, 1, 'PCS', 0)", version, raw);
        jdbc.update("update bom.bom_version set status = 'APPROVED' where id = ?", version);
        jdbc.update("update bom.bom set current_version_id = ? where id = ?", version, bom);
    }

    void approvedBomOf(UUID item, UUID component) {
        UUID bom = UUID.randomUUID(), version = UUID.randomUUID();
        jdbc.update("insert into bom.bom(id, item_id) values (?, ?)", bom, item);
        jdbc.update("insert into bom.bom_version(id, bom_id, version_no, base_qty, base_uom, yield_pct) values (?, ?, 1, 1, 'PCS', 100)", version, bom);
        jdbc.update("insert into bom.bom_line(bom_version_id, line_no, component_item_id, qty_per_base, uom, scrap_pct) values (?, 1, ?, 0.1, 'PCS', 0)", version, component);
        jdbc.update("update bom.bom_version set status = 'APPROVED' where id = ?", version);
        jdbc.update("update bom.bom set current_version_id = ? where id = ?", version, bom);
    }

    String woBody(UUID item) {
        return "{\"factoryId\":\"" + fa + "\",\"itemId\":\"" + item + "\",\"plannedQty\":10,\"uom\":\"PCS\",\"outputWarehouseId\":\"" + whA + "\"}";
    }

    UUID createWo(UUID item) throws Exception {
        String json = send(post("/api/v1/work-orders"), admin, woBody(item)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.replaceAll(".*?\"id\":\"([0-9a-f-]{36})\".*", "$1"));
    }

    JsonNode json(ResultActions r) throws Exception {
        return JsonMapper.builder().build().readTree(r.andReturn().getResponse().getContentAsString());
    }

    void activeProfile(UUID factory, String code) throws Exception {
        String base = "/api/v1/packaging/plant-profiles";
        String id = json(send(post(base), admin, """
                {"factoryId":"%s","plantCode":"%s","companyName":"PT Surya Boga Nusantara","addressLines":["Jl. Contoh 1"],
                 "halalCertId":"SAMPLE-HALAL-1","sharedLineAllergens":{"id":"susu","en":"milk"},"effectiveFrom":"2026-12-23","sample":true}"""
                .formatted(factory, code)).andExpect(status().isCreated())).path("id").asText();
        send(post(base + "/" + id + "/submit"), admin, null).andExpect(status().isOk());
        send(post(base + "/" + id + "/approve"), checker, "{\"note\":\"ok\"}").andExpect(status().isOk());
    }

    static final String SPECS = "/api/v1/packaging/specs";

    UUID draftSpec(UUID finishedGood, String market, String content, UUID packagingItem) throws Exception {
        UUID spec = UUID.fromString(json(send(post(SPECS), admin, PackagingFixtures.createBody(finishedGood, market, content))
                .andExpect(status().isCreated())).path("summary").path("id").asText());
        if (packagingItem != null) setPackagingItem(spec, packagingItem).andExpect(status().isOk());
        return spec;
    }

    ResultActions setPackagingItem(UUID spec, UUID packagingItem) throws Exception {
        return send(put(SPECS + "/" + spec + "/packaging-item"), admin,
                "{\"packagingItemId\":" + (packagingItem == null ? "null" : "\"" + packagingItem + "\"") + "}");
    }

    void approve(UUID spec, int no) throws Exception {
        send(post(SPECS + "/" + spec + "/versions/" + no + "/submit"), admin, null).andExpect(status().isOk());
        send(post(SPECS + "/" + spec + "/versions/" + no + "/approve"), checker, "{\"note\":\"ok\"}").andExpect(status().isOk());
    }

    UUID activeSpec(String market, String content, UUID packagingItem) throws Exception {
        UUID spec = draftSpec(fg, market, content, packagingItem);
        approve(spec, 1);
        return spec;
    }

    UUID draftWo(UUID item) throws Exception {
        approvedBom(item);
        return createWo(item);
    }

    ResultActions release(UUID wo, String query) throws Exception {
        return send(post("/api/v1/work-orders/" + wo + "/release" + query), admin, null);
    }

    List<Map<String, Object>> pins(UUID wo) {
        return jdbc.queryForList("""
                select p.kind, p.plant_code, p.plant_factory_id, v.version_no, s.market from packaging.wo_spec_pin p
                  join packaging.spec_version v on v.id = p.spec_version_id join packaging.spec s on s.id = p.spec_id where p.wo_id = ?""", wo);
    }

    String statusOf(UUID wo) {
        return jdbc.queryForObject("select status from wo.work_order where id = ?", String.class, wo);
    }

    ResultActions output(UUID wo, UUID key, String lotNo) throws Exception {
        return send(post("/api/v1/work-orders/" + wo + "/outputs").header("Idempotency-Key", key.toString()), admin,
                "{\"qty\":5,\"lotNo\":\"" + lotNo + "\"}");
    }

    UUID releasedConversion(String query) throws Exception {
        UUID wo = createWo(film);
        release(wo, query).andExpect(status().isOk());
        return wo;
    }

    List<Map<String, Object>> artOfFilm() {
        return jdbc.queryForList("""
                select a.lot_id, a.plant_code, a.source, a.wo_id, v.version_no from packaging.lot_spec a
                  join packaging.spec_version v on v.id = a.spec_version_id join packaging.spec s on s.id = v.spec_id
                 where s.packaging_item_id = ?""", film);
    }

    UUID receivedLot(UUID item, String lotNo) {
        return tx.execute(t -> posting.post(new PostingCommand(fa, whA, null, item, InventoryClass.RAW, MovementKind.RECEIPT, new BigDecimal("10"), "PCS",
                new LotSpec(lotNo, null, null, null), null, "TEST_RECEIPT", UUID.randomUUID(), "1", UUID.randomUUID(), null)).lotId());
    }

    UUID versionId(UUID spec, int no) {
        return jdbc.queryForObject("select id from packaging.spec_version where spec_id = ? and version_no = ?", UUID.class, spec, no);
    }

    ResultActions recordArt(User by, UUID lot, UUID versionId, UUID factory) throws Exception {
        return send(post("/api/v1/packaging/lots/" + lot + "/art"), by,
                "{\"specVersionId\":\"" + versionId + "\",\"printedForFactoryId\":\"" + factory + "\"}");
    }

}
