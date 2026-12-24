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
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class ConversionWorkOrderIT extends PostgresIT {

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

    private void approvedBomOf(UUID item, UUID component) {
        UUID bom = UUID.randomUUID(), version = UUID.randomUUID();
        jdbc.update("insert into bom.bom(id, item_id) values (?, ?)", bom, item);
        jdbc.update("insert into bom.bom_version(id, bom_id, version_no, base_qty, base_uom, yield_pct) values (?, ?, 1, 1, 'PCS', 100)", version, bom);
        jdbc.update("insert into bom.bom_line(bom_version_id, line_no, component_item_id, qty_per_base, uom, scrap_pct) values (?, 1, ?, 0.1, 'PCS', 0)", version, component);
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

    @Test
    void aFailedReleaseLeavesNoPin() throws Exception {
        activeProfile(fa, codeA);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        UUID wo = draftWo(film);
        // A clashing requirement line makes the release fail after the pin was written.
        jdbc.update("insert into wo.wo_material_requirement(id, wo_id, line_no, component_item_id, component_code, component_name, required_qty, uom, issue_method, is_optional) "
                + "values (?, ?, 1, ?, 'X', 'X', 1, 'PCS', 'MANUAL', false)", UUID.randomUUID(), wo, raw);
        release(wo, "").andExpect(status().is4xxClientError());
        assertThat(pins(wo)).isEmpty();
    }

    // ------------------------------------------------------------ lot art
    private ResultActions output(UUID wo, UUID key, String lotNo) throws Exception {
        return send(post("/api/v1/work-orders/" + wo + "/outputs").header("Idempotency-Key", key.toString()), admin,
                "{\"qty\":5,\"lotNo\":\"" + lotNo + "\"}");
    }

    private UUID releasedConversion(String query) throws Exception {
        UUID wo = createWo(film);
        release(wo, query).andExpect(status().isOk());
        return wo;
    }

    private List<Map<String, Object>> artOfFilm() {
        return jdbc.queryForList("""
                select a.lot_id, a.plant_code, a.source, a.wo_id, v.version_no from packaging.lot_spec a
                  join packaging.spec_version v on v.id = a.spec_version_id join packaging.spec s on s.id = v.spec_id
                 where s.packaging_item_id = ?""", film);
    }

    private UUID receivedLot(UUID item, String lotNo) {
        return tx.execute(t -> posting.post(new PostingCommand(fa, whA, null, item, InventoryClass.RAW, MovementKind.RECEIPT, new BigDecimal("10"), "PCS",
                new LotSpec(lotNo, null, null, null), null, "TEST_RECEIPT", UUID.randomUUID(), "1", UUID.randomUUID(), null)).lotId());
    }

    private UUID versionId(UUID spec, int no) {
        return jdbc.queryForObject("select id from packaging.spec_version where spec_id = ? and version_no = ?", UUID.class, spec, no);
    }

    private ResultActions recordArt(User by, UUID lot, UUID versionId, UUID factory) throws Exception {
        return send(post("/api/v1/packaging/lots/" + lot + "/art"), by,
                "{\"specVersionId\":\"" + versionId + "\",\"printedForFactoryId\":\"" + factory + "\"}");
    }

    private ResultActions art(User by, UUID lot) throws Exception {
        return send(get("/api/v1/packaging/lots/" + lot + "/art"), by, null);
    }

    @Test
    void outputOfAConversionRunRecordsThePinnedArtOnTheLot() throws Exception {
        activeProfile(fa, codeA);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        approvedBom(film);
        UUID wo = releasedConversion("");
        UUID key = UUID.randomUUID();
        output(wo, key, "FILM-1").andExpect(status().isOk());
        output(wo, key, "FILM-1").andExpect(status().isOk());
        assertThat(artOfFilm()).singleElement().satisfies(a -> {
            assertThat(a.get("source")).isEqualTo("CONVERSION");
            assertThat(a.get("wo_id")).isEqualTo(wo);
            assertThat(a.get("plant_code")).isEqualTo(codeA);
            assertThat(a.get("version_no")).isEqualTo(1);
        });
        UUID lot = (UUID) artOfFilm().get(0).get("lot_id");
        art(admin, lot).andExpect(status().isOk()).andExpect(jsonPath("$.applicable").value(true))
                .andExpect(jsonPath("$.art.plantCode").value(codeA)).andExpect(jsonPath("$.art.source").value("CONVERSION"));
    }

    @Test
    void aSecondRunWithOtherArtCannotReuseTheLotNumber() throws Exception {
        activeProfile(fa, codeA);
        UUID spec = activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        approvedBom(film);
        output(releasedConversion(""), UUID.randomUUID(), "FILM-2").andExpect(status().isOk());
        send(post(SPECS + "/" + spec + "/versions"), admin, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isCreated());
        approve(spec, 2);
        UUID second = releasedConversion("");
        output(second, UUID.randomUUID(), "FILM-2").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_ART_CONFLICT"));
        assertThat(jdbc.queryForObject("select count(*) from inv.stock_ledger where correlation_id = ? and movement_kind = 'OUTPUT'", Integer.class, second)).isZero();
        assertThat(jdbc.queryForObject("select completed_base_qty from wo.work_order where id = ?", BigDecimal.class, second)).isZero();
    }

    @Test
    void outputOfAnUnpinnedRunRecordsNothing() throws Exception {
        approvedBom(film);
        output(releasedConversion(""), UUID.randomUUID(), "PLAIN-1").andExpect(status().isOk());
        assertThat(artOfFilm()).isEmpty();
        UUID lot = jdbc.queryForObject("select lot_id from wo.wo_movement where kind = 'OUTPUT' and item_id = ?", UUID.class, film);
        art(admin, lot).andExpect(status().isOk()).andExpect(jsonPath("$.applicable").value(true)).andExpect(jsonPath("$.art").doesNotExist());
    }

    @Test
    void qaRecordsSupplierArtAndCanCorrectIt() throws Exception {
        activeProfile(fa, codeA);
        activeProfile(fb, codeB);
        UUID spec = activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        UUID lot = receivedLot(film, "SUP-1");
        art(admin, lot).andExpect(jsonPath("$.art").doesNotExist()).andExpect(jsonPath("$.choices[0].versionNo").value(1));
        recordArt(admin, lot, versionId(spec, 1), fa).andExpect(status().isOk()).andExpect(jsonPath("$.art.plantCode").value(codeA));
        recordArt(admin, lot, versionId(spec, 1), fb).andExpect(status().isOk()).andExpect(jsonPath("$.art.plantCode").value(codeB));
        assertThat(artOfFilm()).singleElement().satisfies(a -> assertThat(a.get("source")).isEqualTo("SUPPLIER"));
        assertThat(jdbc.queryForObject("select count(*) from audit.audit_log where action = 'PACKAGING_LOT_ART_RECORDED' and entity_id = ?", Integer.class,
                lot)).isEqualTo(2);
    }

    @Test
    void inHouseArtCannotBeOverwritten() throws Exception {
        activeProfile(fa, codeA);
        UUID spec = activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        approvedBom(film);
        output(releasedConversion(""), UUID.randomUUID(), "FILM-3").andExpect(status().isOk());
        UUID lot = (UUID) artOfFilm().get(0).get("lot_id");
        recordArt(admin, lot, versionId(spec, 1), fa).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_ART_CONFLICT"));
    }

    @Test
    void draftArtAndOtherItemsArtAreRefused() throws Exception {
        activeProfile(fa, codeA);
        UUID spec = draftSpec(fg, "DOMESTIC_ID", LOKA_CONTENT, film);
        UUID lot = receivedLot(film, "SUP-2");
        recordArt(admin, lot, versionId(spec, 1), fa).andExpect(jsonPath("$.code").value("PACKAGING_SPEC_NOT_APPROVED"));
        approve(spec, 1);
        recordArt(admin, receivedLot(item("PACKAGING"), "SUP-3"), versionId(spec, 1), fa).andExpect(jsonPath("$.code").value("LOT_ART_ITEM_MISMATCH"));
        recordArt(admin, lot, versionId(spec, 1), fb).andExpect(jsonPath("$.code").value("PLANT_PRINT_PROFILE_MISSING"));
        assertThat(artOfFilm()).isEmpty();
    }

    @Test
    void lotArtIsScopedToTheLotsPlant() throws Exception {
        activeProfile(fa, codeA);
        UUID spec = activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        UUID lot = receivedLot(film, "SUP-4");
        User otherPlant = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fb);
        art(otherPlant, lot).andExpect(status().isNotFound());
        recordArt(otherPlant, lot, versionId(spec, 1), fa).andExpect(status().isNotFound());
        recordArt(TestUsers.create(jdbc, "VIEWER", "FACTORY", fa), lot, versionId(spec, 1), fa).andExpect(status().isForbidden());
        art(admin, receivedLot(raw, "RAW-1")).andExpect(jsonPath("$.applicable").value(false));
    }

    // ------------------------------------------------------------ what a work order prints
    private ResultActions view(User by, UUID wo) throws Exception {
        return send(get("/api/v1/packaging/work-orders/" + wo), by, null);
    }

    @Test
    void beforeReleaseTheViewListsTheMarketsAndAfterReleaseThePin() throws Exception {
        activeProfile(fa, codeA);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        activeSpec("EXPORT_SG", LOKA_EXPORT_CONTENT, film);
        UUID wo = draftWo(film);
        view(admin, wo).andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("CONVERSION"))
                .andExpect(jsonPath("$.markets[0]").value("DOMESTIC_ID")).andExpect(jsonPath("$.markets[1]").value("EXPORT_SG"))
                .andExpect(jsonPath("$.pin").doesNotExist()).andExpect(jsonPath("$.problem").doesNotExist());
        release(wo, "?market=EXPORT_SG").andExpect(status().isOk());
        view(admin, wo).andExpect(jsonPath("$.pin.market").value("EXPORT_SG")).andExpect(jsonPath("$.pin.versionNo").value(1))
                .andExpect(jsonPath("$.pin.versionStatus").value("ACTIVE")).andExpect(jsonPath("$.pin.plantCode").value(codeA))
                .andExpect(jsonPath("$.pin.plantFactoryId").value(fa.toString()));
        view(TestUsers.create(jdbc, "VIEWER", "FACTORY", fb), wo).andExpect(status().isNotFound());
    }

    @Test
    void theViewSaysWhenTheArtIsNotApprovedAndNothingForAPlainItem() throws Exception {
        draftSpec(fg, "DOMESTIC_ID", LOKA_CONTENT, film);
        view(admin, draftWo(film)).andExpect(jsonPath("$.problem").value("PACKAGING_SPEC_NOT_ACTIVE"));
        view(admin, draftWo(item("PACKAGING"))).andExpect(status().isOk()).andExpect(jsonPath("$.kind").doesNotExist());
    }

    // ------------------------------------------------------------ using what was printed
    @Test
    void printedFilmCanBeReservedAndIssuedToAPackingRun() throws Exception {
        approvedBom(film);
        output(releasedConversion(""), UUID.randomUUID(), "FILM-USE").andExpect(status().isOk());
        UUID lot = jdbc.queryForObject("select lot_id from wo.wo_movement where kind = 'OUTPUT' and item_id = ?", UUID.class, film);
        approvedBomOf(fg, film);
        UUID packing = createWo(fg);
        release(packing, "").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select reserved_qty from wo.wo_material_requirement where wo_id = ?", BigDecimal.class, packing)).isPositive();
        send(post("/api/v1/work-orders/" + packing + "/issues").header("Idempotency-Key", UUID.randomUUID().toString()), admin,
                "{\"warehouseId\":\"" + whA + "\",\"lines\":[{\"lineNo\":1,\"qty\":1,\"lotId\":\"" + lot + "\"}]}").andExpect(status().isOk());
    }

    @Test
    void aRunCannotPutItsArtOnALotItDidNotPrint() throws Exception {
        activeProfile(fa, codeA);
        activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        approvedBom(film);
        receivedLot(film, "SUP-MIX");
        output(releasedConversion(""), UUID.randomUUID(), "SUP-MIX").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("LOT_ART_CONFLICT"));
        assertThat(artOfFilm()).isEmpty();
    }

    @Test
    void anUnpinnedRunCannotAddToALotThatCarriesArt() throws Exception {
        activeProfile(fa, codeA);
        UUID spec = activeSpec("DOMESTIC_ID", LOKA_CONTENT, film);
        approvedBom(film);
        UUID pinned = releasedConversion("");
        setPackagingItem(spec, null).andExpect(status().isOk());
        UUID unpinned = releasedConversion("");
        output(pinned, UUID.randomUUID(), "FILM-MIX").andExpect(status().isOk());
        output(unpinned, UUID.randomUUID(), "FILM-MIX").andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_ART_CONFLICT"));
    }
}
