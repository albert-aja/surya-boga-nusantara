package com.sbn.packaging;

import static com.sbn.packaging.PackagingFixtures.LOKA_CONTENT;
import static com.sbn.packaging.PackagingFixtures.LOKA_EXPORT_CONTENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.util.List;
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
import tools.jackson.databind.json.JsonMapper;

/** Needs Docker (Testcontainers). */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class SpecLifecycleIT extends PostgresIT {

    private static final String BASE = "/api/v1/packaging/specs";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    UUID fa, item, packagingItem, rawItem;
    User maker, checker, viewer, factoryManager;
    String tag;

    @BeforeEach
    void fixture() {
        tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OPK" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LPK" + tag);
        fa = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FPK" + tag);
        item = item("FINISHED_GOOD", "LOKA-ORG-30G-" + tag, PackagingFixtures.gtin(Math.abs(tag.hashCode()) % 1_000_000));
        packagingItem = item("PACKAGING", "PK-LOKA-30G-" + tag, null);
        rawItem = item("RAW_MATERIAL", "RM-" + tag, null);
        jdbc.update("insert into compliance.item_release_rule(item_id, bpom_reg_no) values (?, 'BPOM RI MD 000000000001')", item);
        maker = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        checker = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
        factoryManager = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
    }

    private UUID item(String kind, String code, String gtin) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom, status, gtin) values (?, ?, ?, ?, 'PCS', 'ACTIVE', ?)", id, code, code, kind, gtin);
        return id;
    }

    private ResultActions send(MockHttpServletRequestBuilder req, User by, String body) throws Exception {
        req.header("Authorization", by.bearer());
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(req);
    }

    private UUID createSpec(User by, String market, String content) throws Exception {
        String res = send(post(BASE), by, PackagingFixtures.createBody(item, market, content))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonMapper.builder().build().readTree(res).path("summary").path("id").asText());
    }

    private void submit(UUID spec, int no, User by) throws Exception {
        send(post(BASE + "/{id}/versions/{no}/submit", spec, no), by, null).andExpect(status().isOk());
    }

    private void approve(UUID spec, int no, User by) throws Exception {
        send(post(BASE + "/{id}/versions/{no}/approve", spec, no), by, "{\"note\":\"ok\"}").andExpect(status().isOk());
    }

    private List<String> statuses(UUID spec) {
        return jdbc.queryForList("select status from packaging.spec_version where spec_id = ? order by version_no", String.class, spec);
    }

    @Test
    void createsASpecWithADraftFirstVersion() throws Exception {
        send(post(BASE), maker, PackagingFixtures.createBody(item, "DOMESTIC_ID", LOKA_CONTENT))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.itemId").value(item.toString()))
                .andExpect(jsonPath("$.summary.market").value("DOMESTIC_ID"))
                .andExpect(jsonPath("$.summary.brand").value("LOKA"))
                .andExpect(jsonPath("$.summary.flavorCode").value("ORIGINAL"))
                .andExpect(jsonPath("$.summary.sizeCode").value("30g"))
                .andExpect(jsonPath("$.summary.latestVersionNo").value(1))
                .andExpect(jsonPath("$.summary.latestStatus").value("DRAFT"))
                .andExpect(jsonPath("$.summary.currentStatus").doesNotExist())
                .andExpect(jsonPath("$.versions.length()").value(1));
        send(post(BASE), maker, PackagingFixtures.createBody(item, "DOMESTIC_ID", LOKA_CONTENT)).andExpect(status().isConflict());
        send(post(BASE), maker, PackagingFixtures.createBody(item, "EXPORT_SG", LOKA_EXPORT_CONTENT)).andExpect(status().isCreated());
    }

    @Test
    void refusesBadItemsAndContent() throws Exception {
        send(post(BASE), maker, PackagingFixtures.createBody(rawItem, "DOMESTIC_ID", LOKA_CONTENT))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SPEC_ITEM_INVALID"));
        String withBadPackagingItem = """
                {"itemId":"%s","market":"DOMESTIC_ID","packagingItemId":"%s","effectiveFrom":"2026-12-23","content":%s}"""
                .formatted(item, rawItem, LOKA_CONTENT);
        send(post(BASE), maker, withBadPackagingItem)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PACKAGING_ITEM_INVALID"));
        send(post(BASE), maker, PackagingFixtures.createBody(item, "DOMESTIC_ID", LOKA_CONTENT.replace("BATIK_WHITE_GROUND_V1", "NOPE_V1")))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SPEC_CONTENT_INVALID"));
        send(post(BASE), maker, PackagingFixtures.createBody(item, "EXPORT_SG", LOKA_CONTENT))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("EXPORT_MARKS_PRESENT"));
    }

    @Test
    void onlyOrgWideManagersCanWrite() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        send(get(BASE), viewer, null).andExpect(status().isOk());
        send(get(BASE + "/{id}", spec), viewer, null).andExpect(status().isOk());
        send(post(BASE), viewer, PackagingFixtures.createBody(item, "EXPORT_SG", LOKA_EXPORT_CONTENT)).andExpect(status().isForbidden());
        send(post(BASE), factoryManager, PackagingFixtures.createBody(item, "EXPORT_SG", LOKA_EXPORT_CONTENT)).andExpect(status().isForbidden());
    }

    @Test
    void onlyTheCreatorEditsADraftAndOnlyWhileItIsADraft() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        String edit = PackagingFixtures.versionBody(LOKA_CONTENT.replace("\"size_code\": \"30g\"", "\"size_code\": \"30G\""));
        send(put(BASE + "/{id}/versions/{no}", spec, 1), checker, edit).andExpect(status().isForbidden());
        send(put(BASE + "/{id}/versions/{no}", spec, 1), maker, edit).andExpect(status().isOk());
        submit(spec, 1, maker);
        send(put(BASE + "/{id}/versions/{no}", spec, 1), maker, edit).andExpect(status().isConflict());
    }

    @Test
    void incompleteDraftsCannotBeSubmitted() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT.replace("\"id\": \"Singkong, **kelapa**, garam\"", "\"id\": \"  \""));
        send(post(BASE + "/{id}/versions/{no}/submit", spec, 1), maker, null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SPEC_INCOMPLETE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ingredients_text.id")));
        assertThat(statuses(spec)).containsExactly("DRAFT");
    }

    @Test
    void submitNeedsAnEanGtinAndABpomNumberForDomestic() throws Exception {
        jdbc.update("update item.item set gtin = '12345678901234' where id = ?", item);
        jdbc.update("delete from compliance.item_release_rule where item_id = ?", item);
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        send(post(BASE + "/{id}/versions/{no}/submit", spec, 1), maker, null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SPEC_INCOMPLETE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("gtin"), org.hamcrest.Matchers.containsString("bpom_md"))));
    }

    @Test
    void makerCannotApproveOwnSubmissionButACheckerCan() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        submit(spec, 1, maker);
        assertThat(statuses(spec)).containsExactly("IN_REVIEW");
        send(post(BASE + "/{id}/versions/{no}/approve", spec, 1), maker, "{\"note\":\"mine\"}").andExpect(status().is4xxClientError());
        assertThat(statuses(spec)).containsExactly("IN_REVIEW");
        approve(spec, 1, checker);
        assertThat(statuses(spec)).containsExactly("ACTIVE");
        send(get(BASE + "/{id}", spec), viewer, null)
                .andExpect(jsonPath("$.summary.currentVersionNo").value(1))
                .andExpect(jsonPath("$.summary.currentStatus").value("ACTIVE"));
    }

    @Test
    void aSecondVersionSupersedesTheFirstAndOnlyOneStaysActive() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        submit(spec, 1, maker);
        approve(spec, 1, checker);
        send(post(BASE + "/{id}/versions", spec), maker, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isCreated());
        send(post(BASE + "/{id}/versions", spec), maker, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isConflict());
        submit(spec, 2, maker);
        approve(spec, 2, checker);
        assertThat(statuses(spec)).containsExactly("SUPERSEDED", "ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from packaging.spec_version where spec_id = ? and status = 'ACTIVE'", Integer.class, spec)).isEqualTo(1);
        send(get(BASE + "/{id}", spec), viewer, null).andExpect(jsonPath("$.summary.currentVersionNo").value(2));
        // The version in force keeps its own sample flag when the newer draft differs.
        jdbc.update("update packaging.spec_version set sample = true where spec_id = ? and version_no = 2", spec);
        send(post(BASE + "/{id}/versions", spec), maker, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isCreated());
        jdbc.update("update packaging.spec_version set sample = false where spec_id = ? and version_no = 3", spec);
        send(get(BASE + "/{id}", spec), viewer, null)
                .andExpect(jsonPath("$.summary.currentSample").value(true))
                .andExpect(jsonPath("$.summary.sample").value(false));
    }

    @Test
    void approveNeedsAVersionInReview() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        send(post(BASE + "/{id}/versions/{no}/approve", spec, 1), checker, "{\"note\":\"early\"}").andExpect(status().isConflict());
    }

    @Test
    void rejectNeedsANoteAndReturnsTheVersionToDraft() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        submit(spec, 1, maker);
        send(post(BASE + "/{id}/versions/{no}/reject", spec, 1), checker, "{\"note\":\"  \"}").andExpect(status().is4xxClientError());
        assertThat(statuses(spec)).containsExactly("IN_REVIEW");
        send(post(BASE + "/{id}/versions/{no}/reject", spec, 1), checker, "{\"note\":\"Allergen line is wrong\"}").andExpect(status().isOk());
        assertThat(statuses(spec)).containsExactly("DRAFT");
        send(get(BASE + "/{id}/versions/{no}", spec, 1), viewer, null).andExpect(jsonPath("$.decisionNote").value("Allergen line is wrong"));
    }

    @Test
    void discardAndRetire() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        submit(spec, 1, maker);
        approve(spec, 1, checker);
        send(post(BASE + "/{id}/versions", spec), maker, PackagingFixtures.versionBody(LOKA_CONTENT)).andExpect(status().isCreated());
        send(delete(BASE + "/{id}/versions/{no}", spec, 2), maker, null).andExpect(status().isNoContent());
        assertThat(statuses(spec)).containsExactly("ACTIVE");
        send(post(BASE + "/{id}/versions/{no}/retire", spec, 1), checker, "{\"note\":\"discontinued\"}").andExpect(status().isOk());
        assertThat(statuses(spec)).containsExactly("RETIRED");
        send(get(BASE + "/{id}", spec), viewer, null).andExpect(jsonPath("$.summary.currentVersionNo").doesNotExist());

        UUID lone = UUID.fromString(JsonMapper.builder().build().readTree(
                send(post(BASE), maker, PackagingFixtures.createBody(item, "EXPORT_SG", LOKA_EXPORT_CONTENT)).andReturn().getResponse().getContentAsString())
                .path("summary").path("id").asText());
        send(delete(BASE + "/{id}/versions/{no}", lone, 1), maker, null).andExpect(status().isNoContent());
        send(get(BASE + "/{id}", lone), viewer, null).andExpect(status().isNotFound());
    }

    @Test
    void listFiltersByBrandFlavorAndMarket() throws Exception {
        createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        UUID veloItem = item("FINISHED_GOOD", "VELO-CHEESE-25G-" + tag, PackagingFixtures.gtin(Math.abs(tag.hashCode()) % 1_000_000 + 1));
        String velo = LOKA_CONTENT.replace("\"LOKA\"", "\"VELO\"").replace("BATIK_WHITE_GROUND_V1", "POP_ART_POUCH_V1")
                .replace("\"ORIGINAL\"", "\"CHEESE\"").replace("\"30g\"", "\"25g\"").replace("\"30 g\"", "\"25 g\"");
        send(post(BASE), maker, PackagingFixtures.createBody(veloItem, "DOMESTIC_ID", velo)).andExpect(status().isCreated());
        send(get(BASE).param("brand", "VELO").param("itemId", veloItem.toString()), viewer, null)
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].sizeCode").value("25g")).andExpect(jsonPath("$[0].itemCode").value("VELO-CHEESE-25G-" + tag));
        send(get(BASE).param("flavorCode", "ORIGINAL").param("itemId", item.toString()), viewer, null)
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].brand").value("LOKA"));
        send(get(BASE).param("market", "EXPORT_SG").param("itemId", item.toString()), viewer, null)
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void thePackagingItemCanBeSetLaterAndBelongsToOneProductOnly() throws Exception {
        UUID spec = createSpec(maker, "DOMESTIC_ID", LOKA_CONTENT);
        String body = "{\"packagingItemId\":\"" + packagingItem + "\"}";
        send(put(BASE + "/{id}/packaging-item", spec), viewer, body).andExpect(status().isForbidden());
        send(put(BASE + "/{id}/packaging-item", spec), maker, body).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.packagingItemId").value(packagingItem.toString()));
        send(put(BASE + "/{id}/packaging-item", spec), maker, "{\"packagingItemId\":\"" + rawItem + "\"}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PACKAGING_ITEM_INVALID"));
        UUID other = item("FINISHED_GOOD", "LOKA-OTHER-" + tag, null);
        String second = send(post(BASE), maker, PackagingFixtures.createBody(other, "DOMESTIC_ID", LOKA_CONTENT))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String secondId = JsonMapper.builder().build().readTree(second).path("summary").path("id").asText();
        send(put(BASE + "/{id}/packaging-item", secondId), maker, body)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PACKAGING_ITEM_TAKEN"));
        send(put(BASE + "/{id}/packaging-item", spec), maker, "{\"packagingItemId\":null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.packagingItemId").doesNotExist());
    }
}
