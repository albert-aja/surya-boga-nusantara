package com.sbn.packaging;

import static com.sbn.packaging.PackagingFixtures.LOKA_CONTENT;
import static com.sbn.packaging.PackagingFixtures.LOKA_EXPORT_CONTENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Printed packaging made in-house: an ordinary work order whose output is a PACKAGING item. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class ConversionWorkOrderIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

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
    private static String letters() {
        StringBuilder out = new StringBuilder("K");
        for (char c : UUID.randomUUID().toString().replace("-", "").substring(0, 7).toCharArray()) out.append((char) ('A' + Character.digit(c, 16)));
        return out.toString();
    }

    private UUID item(String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, is_lot_tracked) values (?, ?, 'Conv item', ?, 'PCS', true)",
                id, "C" + id.toString().substring(0, 10).toUpperCase(), kind);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), id, fa);
        return id;
    }

    private ResultActions send(MockHttpServletRequestBuilder req, User by, String body) throws Exception {
        req.header("Authorization", by.bearer());
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(req);
    }

    private void approvedBom(UUID item) {
        UUID bom = UUID.randomUUID(), version = UUID.randomUUID();
        jdbc.update("insert into bom.bom(id, item_id) values (?, ?)", bom, item);
        jdbc.update("insert into bom.bom_version(id, bom_id, version_no, base_qty, base_uom, yield_pct) values (?, ?, 1, 1, 'PCS', 100)", version, bom);
        jdbc.update("insert into bom.bom_line(bom_version_id, line_no, component_item_id, qty_per_base, uom, scrap_pct) values (?, 1, ?, 1, 'PCS', 0)", version, raw);
        jdbc.update("update bom.bom_version set status = 'APPROVED' where id = ?", version);
        jdbc.update("update bom.bom set current_version_id = ? where id = ?", version, bom);
    }

    private String woBody(UUID item) {
        return "{\"factoryId\":\"" + fa + "\",\"itemId\":\"" + item + "\",\"plannedQty\":10,\"uom\":\"PCS\",\"outputWarehouseId\":\"" + whA + "\"}";
    }

    private UUID createWo(UUID item) throws Exception {
        String json = send(post("/api/v1/work-orders"), admin, woBody(item)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.replaceAll(".*?\"id\":\"([0-9a-f-]{36})\".*", "$1"));
    }

    @Test
    void aPrintedPackagingItemCanHaveABomRoutingPlanAndWorkOrder() throws Exception {
        UUID other = item("PACKAGING");
        send(post("/api/v1/boms"), admin, "{\"itemId\":\"" + other + "\",\"content\":{\"baseQty\":1,\"baseUom\":\"PCS\",\"yieldPct\":100,\"changeNote\":\"n\","
                + "\"lines\":[{\"componentItemId\":\"" + raw + "\",\"qtyPerBase\":1,\"uom\":\"PCS\"}]}}").andExpect(status().isCreated());
        send(post("/api/v1/routings"), admin, "{\"itemId\":\"" + film + "\",\"content\":{\"changeNote\":\"n\",\"operations\":["
                + "{\"seq\":10,\"name\":\"Print\",\"workstationType\":\"PRINT\",\"setupMin\":1,\"runMinPerUnit\":1}]}}").andExpect(status().isCreated());
        LocalDate from = LocalDate.now();
        send(post("/api/v1/production-plans"), admin, """
                {"factoryId":"%s","name":"Film run","periodFrom":"%s","periodTo":"%s",
                 "lines":[{"itemId":"%s","plannedQty":10,"uom":"PCS","dueDate":"%s","priority":3,"source":"MANUAL","outputWarehouseId":"%s"}]}"""
                .formatted(fa, from, from.plusDays(7), film, from.plusDays(3), whA)).andExpect(status().isCreated());
        approvedBom(film);
        UUID wo = createWo(film);
        send(post("/api/v1/work-orders/" + wo + "/release"), admin, null).andExpect(status().isOk());
    }

    @Test
    void aRawMaterialStillCannotBeProduced() throws Exception {
        send(post("/api/v1/work-orders"), admin, woBody(raw)).andExpect(status().is4xxClientError());
    }

    // ------------------------------------------------------------ pinning at release
    private JsonNode json(ResultActions r) throws Exception {
        return JsonMapper.builder().build().readTree(r.andReturn().getResponse().getContentAsString());
    }

    private void activeProfile(UUID factory, String code) throws Exception {
        String base = "/api/v1/packaging/plant-profiles";
        String id = json(send(post(base), admin, """
                {"factoryId":"%s","plantCode":"%s","companyName":"PT Surya Boga Nusantara","addressLines":["Jl. Contoh 1"],
                 "halalCertId":"SAMPLE-HALAL-1","sharedLineAllergens":{"id":"susu","en":"milk"},"effectiveFrom":"2026-12-23","sample":true}"""
                .formatted(factory, code)).andExpect(status().isCreated())).path("id").asText();
        send(post(base + "/" + id + "/submit"), admin, null).andExpect(status().isOk());
        send(post(base + "/" + id + "/approve"), checker, "{\"note\":\"ok\"}").andExpect(status().isOk());
    }

    private static final String SPECS = "/api/v1/packaging/specs";

    private UUID draftSpec(UUID finishedGood, String market, String content, UUID packagingItem) throws Exception {
        UUID spec = UUID.fromString(json(send(post(SPECS), admin, PackagingFixtures.createBody(finishedGood, market, content))
                .andExpect(status().isCreated())).path("summary").path("id").asText());
        if (packagingItem != null) setPackagingItem(spec, packagingItem).andExpect(status().isOk());
        return spec;
    }

    private ResultActions setPackagingItem(UUID spec, UUID packagingItem) throws Exception {
        return send(put(SPECS + "/" + spec + "/packaging-item"), admin,
                "{\"packagingItemId\":" + (packagingItem == null ? "null" : "\"" + packagingItem + "\"") + "}");
    }

    private void approve(UUID spec, int no) throws Exception {
        send(post(SPECS + "/" + spec + "/versions/" + no + "/submit"), admin, null).andExpect(status().isOk());
        send(post(SPECS + "/" + spec + "/versions/" + no + "/approve"), checker, "{\"note\":\"ok\"}").andExpect(status().isOk());
    }

    private UUID activeSpec(String market, String content, UUID packagingItem) throws Exception {
        UUID spec = draftSpec(fg, market, content, packagingItem);
        approve(spec, 1);
        return spec;
    }

    private UUID draftWo(UUID item) throws Exception {
        approvedBom(item);
        return createWo(item);
    }

    private ResultActions release(UUID wo, String query) throws Exception {
        return send(post("/api/v1/work-orders/" + wo + "/release" + query), admin, null);
    }

    private List<Map<String, Object>> pins(UUID wo) {
        return jdbc.queryForList("""
                select p.kind, p.plant_code, p.plant_factory_id, v.version_no, s.market from packaging.wo_spec_pin p
                  join packaging.spec_version v on v.id = p.spec_version_id join packaging.spec s on s.id = p.spec_id where p.wo_id = ?""", wo);
    }

    private String statusOf(UUID wo) {
        return jdbc.queryForObject("select status from wo.work_order where id = ?", String.class, wo);
    }

    private void refused(UUID wo, String query, String code) throws Exception {
        release(wo, query).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value(code));
        assertThat(statusOf(wo)).isEqualTo("DRAFT");
        assertThat(pins(wo)).isEmpty();
    }

    @Test
    void releasePinsTheActiveVersionAndTheOwnPlantCode() throws Exception {
        activeProfile(fa, codeA);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        UUID conversion = draftWo(film), packing = draftWo(fg);
        release(conversion, "").andExpect(status().isOk());
        release(packing, "").andExpect(status().isOk());
        assertThat(pins(conversion)).singleElement().satisfies(p -> {
            assertThat(p.get("kind")).isEqualTo("CONVERSION");
            assertThat(p.get("plant_code")).isEqualTo(codeA);
            assertThat(p.get("version_no")).isEqualTo(1);
        });
        assertThat(pins(packing)).singleElement().satisfies(p -> assertThat(p.get("kind")).isEqualTo("PACKING"));
    }

    @Test
    void aLaterApprovedVersionDoesNotMoveThePin() throws Exception {
        activeProfile(fa, codeA);
        UUID spec = activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        UUID wo = draftWo(film);
        release(wo, "").andExpect(status().isOk());
        send(post(SPECS + "/" + spec + "/versions"), admin, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isCreated());
        approve(spec, 2);
        assertThat(pins(wo)).singleElement().satisfies(p -> assertThat(p.get("version_no")).isEqualTo(1));
    }

    @Test
    void twoActiveMarketsMakeReleaseAskAndThePickedOneIsPinned() throws Exception {
        activeProfile(fa, codeA);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        activeSpec("EXPORT_SG", LOKA_EXPORT_CONTENT, film);
        UUID wo = draftWo(film);
        refused(wo, "", "PACKAGING_MARKET_REQUIRED");
        refused(wo, "?market=EXPORT_MY", "PACKAGING_MARKET_UNKNOWN");
        release(wo, "?market=EXPORT_SG").andExpect(status().isOk());
        assertThat(pins(wo)).singleElement().satisfies(p -> assertThat(p.get("market")).isEqualTo("EXPORT_SG"));
    }

    @Test
    void aConversionRunWithOnlyADraftSpecIsRefused() throws Exception {
        activeProfile(fa, codeA);
        draftSpec(fg, "DOMESTIC_ID", LOKA_CONTENT, film);
        refused(draftWo(film), "", "PACKAGING_SPEC_NOT_ACTIVE");
    }

    @Test
    void aFinishedGoodWithOnlyADraftSpecReleasesUnpinned() throws Exception {
        draftSpec(fg, "DOMESTIC_ID", LOKA_CONTENT, null);
        UUID wo = draftWo(fg);
        release(wo, "").andExpect(status().isOk());
        assertThat(pins(wo)).isEmpty();
    }

    @Test
    void noActivePlantProfileRefusesTheRelease() throws Exception {
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        UUID wo = draftWo(film);
        refused(wo, "", "PLANT_PRINT_PROFILE_MISSING");
        assertThat(jdbc.queryForObject("select count(*) from wo.wo_material_requirement where wo_id = ?", Integer.class, wo)).isZero();
    }

    @Test
    void aConversionRunCanPrintForAnotherPlantButAPackingRunCannot() throws Exception {
        activeProfile(fa, codeA);
        activeProfile(fb, codeB);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        UUID conversion = draftWo(film);
        release(conversion, "?printedForFactoryId=" + fb).andExpect(status().isOk());
        assertThat(pins(conversion)).singleElement().satisfies(p -> {
            assertThat(p.get("plant_factory_id")).isEqualTo(fb);
            assertThat(p.get("plant_code")).isEqualTo(codeB);
        });
        refused(draftWo(fg), "?printedForFactoryId=" + fb, "PRINTED_FOR_NOT_ALLOWED");
    }

    @Test
    void aPackagingItemNotLotTrackedIsRefused() throws Exception {
        activeProfile(fa, codeA);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        jdbc.update("update item.item set is_lot_tracked = false where id = ?", film);
        refused(draftWo(film), "", "PACKAGING_ITEM_NOT_LOT_TRACKED");
    }
}
