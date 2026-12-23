package com.pms.packaging;

import static com.pms.packaging.PackagingFixtures.LOKA_CONTENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.support.PostgresIT;
import com.pms.support.TestUsers;
import com.pms.support.TestUsers.User;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Needs Docker (Testcontainers). */
@org.springframework.context.annotation.Import(com.pms.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class ProofApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    UUID fa, fb, wa, wb, item, spec;
    User admin, viewerA;
    String tag, codeA, codeB, gtin;

    @BeforeEach
    void fixture() {
        tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OPR" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LPR" + tag);
        fa = factory(org, le, "FRA" + tag);
        fb = factory(org, le, "FRB" + tag);
        wa = warehouse(fa);
        wb = warehouse(fb);
        gtin = PackagingFixtures.gtin(Math.abs(tag.hashCode()) % 1_000_000);
        item = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, status, gtin) values (?, ?, 'Loka Original 30 g', 'FINISHED_GOOD', 'PCS', 'ACTIVE', ?)", item, "LOKA-" + tag, gtin);
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_reg_no) values (?, 'BPOM RI MD 000000000001')", item);
        jdbc.update("insert into compliance.item_compliance(item_id, halal_required) values (?, true)", item);
        codeA = letters(tag, 0);
        codeB = letters(tag, 4);
        plant(fa, codeA);
        spec = spec(item, "DOMESTIC_ID", LOKA_CONTENT, "ACTIVE");
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewerA = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
    }

    private static String letters(String tag, int from) {
        StringBuilder out = new StringBuilder("Q");
        for (int i = from; i < from + 4; i++) out.append((char) ('A' + Character.digit(tag.charAt(i % tag.length()), 16) + (i % 3)));
        return out.toString();
    }

    private UUID factory(UUID org, UUID le, String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", id, org, le, code);
        return id;
    }

    private UUID warehouse(UUID factory) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'W1', 'WH')", id, factory);
        return id;
    }

    private void plant(UUID factory, String code) {
        jdbc.update("""
                insert into packaging.plant_profile(id, factory_id, plant_code, version_no, status, sample, company_name, address_lines, halal_cert_id,
                                                    shared_line_allergens, effective_from, created_by)
                values (?, ?, ?, 1, 'ACTIVE', true, 'PT Surya Boga Nusantara', ?::jsonb, 'SAMPLE-HALAL-1', '{"id":"susu","en":"milk"}'::jsonb, current_date, ?)""",
                UUID.randomUUID(), factory, code, "[\"Sample Industrial Estate\", \"" + code + " 15710, Indonesia\"]", UUID.randomUUID());
    }

    /** Inserts a spec with one version in the given status (set straight in the table; the approval flow has its own tests). */
    private UUID spec(UUID itemId, String market, String content, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into packaging.spec(id, item_id, market) values (?, ?, ?)", id, itemId, market);
        version(id, 1, status, content);
        return id;
    }

    private void version(UUID specId, int no, String status, String content) {
        UUID versionId = UUID.randomUUID();
        jdbc.update("""
                insert into packaging.spec_version(id, spec_id, version_no, status, sample, content, effective_from, created_by)
                values (?, ?, ?, ?, true, ?::jsonb, current_date, ?)""", versionId, specId, no, status, content, UUID.randomUUID());
        if ("ACTIVE".equals(status)) jdbc.update("update packaging.spec set current_version_id = ? where id = ?", versionId, specId);
    }

    private UUID lot(String lotNo, Instant expires) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no, expires_at) values (?, ?, ?, ?)", id, item, lotNo, expires == null ? null : Timestamp.from(expires));
        return id;
    }

    private void stock(UUID factory, UUID warehouse, UUID lot) {
        jdbc.update("""
                insert into inv.stock_balance(factory_id, warehouse_id, bin_key, item_id, lot_key, lot_id, inventory_class, qty_on_hand)
                values (?, ?, '00000000-0000-0000-0000-000000000000', ?, ?, ?, 'FG', 5)""", factory, warehouse, item, lot, lot);
    }

    private void received(UUID factory, UUID warehouse, UUID lot) {
        UUID supplier = UUID.randomUUID(), receipt = UUID.randomUUID();
        jdbc.update("insert into proc.supplier(id, code, name) values (?, ?, 'Acme')", supplier, "S" + UUID.randomUUID().toString().substring(0, 8));
        jdbc.update("insert into proc.goods_receipt(id, no, factory_id, warehouse_id, supplier_id, status, posted_at) values (?, ?, ?, ?, ?, 'POSTED', now())",
                receipt, "GRN-" + UUID.randomUUID().toString().substring(0, 8), factory, warehouse, supplier);
        jdbc.update("insert into proc.goods_receipt_line(id, receipt_id, line_no, item_id, qty, uom, lot_id) values (?, ?, 1, ?, 5, 'PCS', ?)",
                UUID.randomUUID(), receipt, item, lot);
    }

    /** A work order in the factory that issued an input lot and output this lot. */
    private void producedIn(UUID factory, UUID outputLot) {
        UUID inputLot = lot("IN-" + UUID.randomUUID().toString().substring(0, 6), null), woId = UUID.randomUUID(), reqId = UUID.randomUUID();
        jdbc.update("""
                insert into wo.work_order(id, no, factory_id, item_id, item_code, item_name, planned_qty, uom, planned_base_qty, status, planned_start, planned_end, completed_base_qty)
                values (?, ?, ?, ?, 'X', 'Loka', 10, 'PCS', 10, 'COMPLETED', ?, ?, 10)""", woId, "WO-" + UUID.randomUUID().toString().substring(0, 8), factory, item,
                Date.valueOf(LocalDate.now()), Date.valueOf(LocalDate.now()));
        jdbc.update("""
                insert into wo.wo_material_requirement(id, wo_id, line_no, component_item_id, component_code, component_name, required_qty, uom, issue_method)
                values (?, ?, 1, ?, 'X', 'Cassava', 10, 'PCS', 'MANUAL')""", reqId, woId, item);
        jdbc.update("""
                insert into wo.wo_movement(id, wo_id, kind, requirement_id, batch_id, line_idx, doc_no, item_id, item_code, qty, uom, qty_base, recorded_at, lot_id)
                values (?, ?, 'ISSUE', ?, ?, 1, 'ISS-1', ?, 'X', 10, 'PCS', 10, ?, ?)""", UUID.randomUUID(), woId, reqId, UUID.randomUUID(), item, Timestamp.from(Instant.now()), inputLot);
        jdbc.update("""
                insert into wo.wo_movement(id, wo_id, kind, batch_id, line_idx, doc_no, item_id, item_code, qty, uom, qty_base, recorded_at, lot_id)
                values (?, ?, 'OUTPUT', ?, 1, 'OUT-1', ?, 'X', 10, 'PCS', 10, ?, ?)""", UUID.randomUUID(), woId, UUID.randomUUID(), item, Timestamp.from(Instant.now()), outputLot);
    }

    private ResultActions proof(User by, UUID specId, int no, String... params) throws Exception {
        MockHttpServletRequestBuilder req = get("/api/v1/packaging/specs/{id}/versions/{no}/proof", specId, no).header("Authorization", by.bearer());
        for (int i = 0; i < params.length; i += 2) req.param(params[i], params[i + 1]);
        return mvc.perform(req);
    }

    @Test
    void proofWithoutALotUsesPlaceholders() throws Exception {
        proof(admin, spec, 1, "factoryId", fa.toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.market").value("DOMESTIC_ID"))
                .andExpect(jsonPath("$.spec_status").value("ACTIVE"))
                .andExpect(jsonPath("$.sample").value(true))
                .andExpect(jsonPath("$.brand").value("LOKA"))
                .andExpect(jsonPath("$.gtin").value(gtin))
                .andExpect(jsonPath("$['1_plant'].plant_code").value(codeA))
                .andExpect(jsonPath("$['1_plant'].halal_cert_id").value("SAMPLE-HALAL-1"))
                .andExpect(jsonPath("$['4_market_region'].regulatory.bpom_md").value("BPOM RI MD 000000000001"))
                .andExpect(jsonPath("$['4_market_region'].regulatory.show_halal_front").value(true))
                .andExpect(jsonPath("$['5_live_overprint'].kode_produksi").value("<LOT NO>"))
                .andExpect(jsonPath("$['5_live_overprint'].best_before").value("<BEST BEFORE>"))
                .andExpect(jsonPath("$.proof_meta.plant_factory_id").value(fa.toString()))
                .andExpect(jsonPath("$.proof_meta.version_no").value(1));
    }

    @Test
    void proofWithALotStampsTheLotNumberAndBestBefore() throws Exception {
        UUID lot = lot("LOT-" + tag, Instant.parse("2027-06-21T10:00:00Z"));
        received(fa, wa, lot);
        proof(admin, spec, 1, "lotId", lot.toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['5_live_overprint'].kode_produksi").value("LOT-" + tag))
                .andExpect(jsonPath("$['5_live_overprint'].best_before").value("21 JUN 2027"));
    }

    @Test
    void anExportProofHasNoDomesticValuesEvenIfTheStoredContentDoes() throws Exception {
        UUID exportSpec = spec(item, "EXPORT_SG", LOKA_CONTENT, "ACTIVE"); // content still carries sni and a QR payload
        proof(admin, exportSpec, 1, "factoryId", fa.toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.market").value("EXPORT_SG"))
                .andExpect(jsonPath("$['4_market_region'].regulatory.bpom_md").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$['4_market_region'].regulatory.sni_standard_back").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$['4_market_region'].regulatory.bpom_qr_payload").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void onlyTheActiveVersionIsLabelledActive() throws Exception {
        version(spec, 2, "DRAFT", LOKA_CONTENT);
        proof(admin, spec, 2, "factoryId", fa.toString()).andExpect(jsonPath("$.spec_status").value("DRAFT"));
        UUID other = spec(item, "EXPORT_SG", LOKA_CONTENT, "SUPERSEDED");
        proof(admin, other, 1, "factoryId", fa.toString()).andExpect(jsonPath("$.spec_status").value("DRAFT"));
        proof(admin, spec, 1, "factoryId", fa.toString()).andExpect(jsonPath("$.spec_status").value("ACTIVE"));
    }

    @Test
    void aLotProducedInBIsProofedForBEvenWhenHeldInA() throws Exception {
        plant(fb, codeB);
        UUID lot = lot("LOT-" + tag, null);
        producedIn(fb, lot);
        stock(fa, wa, lot);
        proof(admin, spec, 1, "lotId", lot.toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$['1_plant'].plant_code").value(codeB))
                .andExpect(jsonPath("$.proof_meta.plant_factory_id").value(fb.toString()))
                .andExpect(jsonPath("$['5_live_overprint'].best_before").value(""));
    }

    @Test
    void aReceivedLotUsesTheReceivingFactory() throws Exception {
        UUID lot = lot("LOT-" + tag, null);
        received(fa, wa, lot);
        proof(admin, spec, 1, "lotId", lot.toString()).andExpect(jsonPath("$.proof_meta.plant_factory_id").value(fa.toString()));
    }

    @Test
    void aLotWithNoClearPlantIsRejected() throws Exception {
        UUID lot = lot("LOT-" + tag, null);
        stock(fa, wa, lot);
        stock(fb, wb, lot);
        proof(admin, spec, 1, "lotId", lot.toString()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_PLANT_UNKNOWN"));
        UUID bare = lot("BARE-" + tag, null);
        proof(admin, spec, 1, "lotId", bare.toString()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_PLANT_UNKNOWN"));
    }

    @Test
    void aLotWithOnlyOneStockFactoryUsesIt() throws Exception {
        UUID lot = lot("LOT-" + tag, null);
        stock(fa, wa, lot);
        proof(admin, spec, 1, "lotId", lot.toString()).andExpect(jsonPath("$.proof_meta.plant_factory_id").value(fa.toString()));
    }

    @Test
    void theRequestedFactoryMustMatchTheDerivedPlant() throws Exception {
        UUID lot = lot("LOT-" + tag, null);
        received(fa, wa, lot);
        plant(fb, codeB);
        proof(admin, spec, 1, "lotId", lot.toString(), "factoryId", fb.toString())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PLANT_FACTORY_MISMATCH"));
        proof(admin, spec, 1, "lotId", lot.toString(), "factoryId", fa.toString()).andExpect(status().isOk());
    }

    @Test
    void aFactoryIsRequiredWithoutALot() throws Exception {
        proof(admin, spec, 1).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("FACTORY_REQUIRED"));
    }

    @Test
    void aMissingPlantProfileIsRejected() throws Exception {
        proof(admin, spec, 1, "factoryId", fb.toString())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PLANT_PRINT_PROFILE_MISSING"));
    }

    @Test
    void aWrongPlantCodeIsRejected() throws Exception {
        proof(admin, spec, 1, "factoryId", fa.toString(), "plantCode", "ZZZ")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PLANT_CODE_MISMATCH"));
        proof(admin, spec, 1, "factoryId", fa.toString(), "plantCode", codeA).andExpect(status().isOk());
    }

    @Test
    void aViewerOutsideTheFactoryGets404() throws Exception {
        plant(fb, codeB);
        proof(viewerA, spec, 1, "factoryId", fb.toString()).andExpect(status().isNotFound());
        proof(viewerA, spec, 1, "factoryId", fa.toString()).andExpect(status().isOk());
    }

    @Test
    void anUnknownVersionIs404() throws Exception {
        proof(admin, spec, 9, "factoryId", fa.toString()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Packaging spec version not found")));
        proof(admin, UUID.randomUUID(), 1, "factoryId", fa.toString()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Packaging spec not found")));
    }

    @Test
    void aScopedViewerNeverGetsAGuessedPlantForALotMadeInAFactoryTheyCannotSee() throws Exception {
        plant(fb, codeB);
        UUID madeInB = lot("MADEB-" + tag, null);
        producedIn(fb, madeInB);
        stock(fa, wa, madeInB);
        // the admin sees the truth (B); the A-only viewer must not be handed A's address as if it were the plant
        proof(admin, spec, 1, "lotId", madeInB.toString()).andExpect(jsonPath("$.proof_meta.plant_factory_id").value(fb.toString()));
        proof(viewerA, spec, 1, "lotId", madeInB.toString()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_PLANT_UNKNOWN"));

        UUID inBoth = lot("BOTH-" + tag, null);
        stock(fa, wa, inBoth);
        stock(fb, wb, inBoth);
        proof(admin, spec, 1, "lotId", inBoth.toString()).andExpect(jsonPath("$.code").value("LOT_PLANT_UNKNOWN"));
        proof(viewerA, spec, 1, "lotId", inBoth.toString()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_PLANT_UNKNOWN"));

        UUID madeInA = lot("MADEA-" + tag, null);
        producedIn(fa, madeInA);
        proof(viewerA, spec, 1, "lotId", madeInA.toString()).andExpect(status().isOk()).andExpect(jsonPath("$.proof_meta.plant_factory_id").value(fa.toString()));
    }

    @Test
    void aLotOfAnotherProductIsRefused() throws Exception {
        UUID other = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, status) values (?, ?, 'Velo Cheese 25 g', 'FINISHED_GOOD', 'PCS', 'ACTIVE')", other, "VELO-" + tag);
        UUID foreign = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no) values (?, ?, ?)", foreign, other, "FOREIGN-" + tag);
        received(fa, wa, foreign);
        proof(admin, spec, 1, "lotId", foreign.toString()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_ITEM_MISMATCH"));
    }

    @Test
    void aProducedLotWhoseWorkOrderLeftNoTraceIsNotGuessedFromItsStock() throws Exception {
        UUID lot = UUID.randomUUID();
        jdbc.update("insert into inv.lot(id, item_id, lot_no, origin) values (?, ?, ?, 'PRODUCTION')", lot, item, "UNTRACED-" + tag);
        stock(fa, wa, lot); // moved here; no work-order edge and no receipt say where it was made
        proof(admin, spec, 1, "lotId", lot.toString()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("LOT_PLANT_UNKNOWN"));
    }

    @Test
    void aSamplePlantProfileMarksTheProofAsSampleEvenForARealSpecVersion() throws Exception {
        jdbc.update("update packaging.spec_version set sample = false where spec_id = ?", spec);
        proof(admin, spec, 1, "factoryId", fa.toString()).andExpect(jsonPath("$.sample").value(true)); // the profile is sample data
        jdbc.update("update packaging.plant_profile set sample = false where factory_id = ?", fa);
        proof(admin, spec, 1, "factoryId", fa.toString()).andExpect(jsonPath("$.sample").value(false));
    }

    @Test
    void theResponseKeysMatchTheExampleFixture() throws Exception {
        String body = proof(admin, spec, 1, "factoryId", fa.toString()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonMapper json = JsonMapper.builder().build();
        JsonNode example = json.readTree(Files.readString(Path.of("../docs/domain/flatprint-proof.example.json")));
        assertThat(PackagingFixtures.paths(json.readTree(body))).isEqualTo(PackagingFixtures.paths(example));
    }
}
