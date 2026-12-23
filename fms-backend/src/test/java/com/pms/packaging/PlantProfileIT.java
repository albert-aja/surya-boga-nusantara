package com.pms.packaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.support.PostgresIT;
import com.pms.support.TestUsers;
import com.pms.support.TestUsers.User;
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
@org.springframework.context.annotation.Import(com.pms.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class PlantProfileIT extends PostgresIT {

    private static final String BASE = "/api/v1/packaging/plant-profiles";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    UUID fa, fb;
    User maker, checker, viewerA;
    /** The tests share one database and a plant code is active in one factory only, so each test uses its own codes. */
    String code1, code2;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OPP" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LPP" + tag);
        fa = factory(org, le, "FPA" + tag);
        fb = factory(org, le, "FPB" + tag);
        maker = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        checker = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewerA = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
        code1 = letters(tag, 0);
        code2 = letters(tag, 4);
    }

    /** Four capital letters made from the tag, unique enough per test run. */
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

    private ResultActions send(MockHttpServletRequestBuilder req, User by, String body) throws Exception {
        req.header("Authorization", by.bearer());
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(req);
    }

    private static String body(UUID factory, String code) {
        return """
                {"factoryId":"%s","plantCode":"%s","companyName":"PT Surya Boga Nusantara","addressLines":["Jl. Contoh 1","Tangerang 15710"],
                 "halalCertId":"SAMPLE-HALAL-1","sharedLineAllergens":{"id":"susu, kedelai","en":"milk, soy"},"effectiveFrom":"2026-12-23","sample":true}"""
                .formatted(factory, code);
    }

    private UUID create(User by, UUID factory, String code) throws Exception {
        String res = send(post(BASE), by, body(factory, code)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonMapper.builder().build().readTree(res).path("id").asText());
    }

    private void submit(UUID id, User by) throws Exception {
        send(post(BASE + "/{id}/submit", id), by, null).andExpect(status().isOk());
    }

    private void approve(UUID id, User by) throws Exception {
        send(post(BASE + "/{id}/approve", id), by, "{\"note\":\"ok\"}").andExpect(status().isOk());
    }

    private List<String> statuses(UUID factory) {
        return jdbc.queryForList("select status from packaging.plant_profile where factory_id = ? order by version_no", String.class, factory);
    }

    @Test
    void lifecycleActivatesAndSupersedes() throws Exception {
        UUID v1 = create(maker, fa, code1);
        send(get(BASE + "/{id}", v1), viewerA, null).andExpect(jsonPath("$.versionNo").value(1)).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.plantCode").value(code1)).andExpect(jsonPath("$.addressLines[1]").value("Tangerang 15710"))
                .andExpect(jsonPath("$.sharedLineAllergens.en").value("milk, soy"));
        submit(v1, maker);
        approve(v1, checker);
        assertThat(statuses(fa)).containsExactly("ACTIVE");
        UUID v2 = create(maker, fa, code1);
        submit(v2, maker);
        approve(v2, checker);
        assertThat(statuses(fa)).containsExactly("SUPERSEDED", "ACTIVE");
        send(get(BASE).param("factoryId", fa.toString()), viewerA, null).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void aFactoryHasOnlyOneOpenProfileAtATime() throws Exception {
        create(maker, fa, code1);
        send(post(BASE), maker, body(fa, code1)).andExpect(status().isConflict());
    }

    @Test
    void makerCannotApproveOwnProfile() throws Exception {
        UUID id = create(maker, fa, code1);
        submit(id, maker);
        send(post(BASE + "/{id}/approve", id), maker, "{\"note\":\"mine\"}").andExpect(status().is4xxClientError());
        assertThat(statuses(fa)).containsExactly("IN_REVIEW");
    }

    @Test
    void plantCodeIsUniqueAmongActiveProfiles() throws Exception {
        UUID a = create(maker, fa, code1);
        submit(a, maker);
        approve(a, checker);
        UUID b = create(maker, fb, code1);
        submit(b, maker);
        send(post(BASE + "/{id}/approve", b), checker, "{\"note\":\"ok\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLANT_CODE_IN_USE"));
        assertThat(statuses(fb)).containsExactly("IN_REVIEW");
        send(post(BASE + "/{id}/retire", a), checker, "{\"note\":\"moved\"}").andExpect(status().isOk());
        approve(b, checker);
        assertThat(statuses(fb)).containsExactly("ACTIVE");
    }

    @Test
    void incompleteProfilesCannotBeSubmitted() throws Exception {
        String empty = """
                {"factoryId":"%s","plantCode":"%s","companyName":"","addressLines":["  "],"sharedLineAllergens":{"id":"susu","en":""},"effectiveFrom":"2026-12-23"}"""
                .formatted(fa, code1);
        String res = send(post(BASE), maker, empty).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonMapper.builder().build().readTree(res).path("id").asText());
        send(post(BASE + "/{id}/submit", id), maker, null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SPEC_INCOMPLETE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("company_name"), org.hamcrest.Matchers.containsString("address_lines"),
                        org.hamcrest.Matchers.containsString("shared_line_allergens.en"))));
    }

    @Test
    void codeIsUpperCasedAndValidatedAndTheFactoryMustExist() throws Exception {
        UUID id = create(maker, fa, code1.toLowerCase());
        assertThat(jdbc.queryForObject("select plant_code from packaging.plant_profile where id = ?", String.class, id)).isEqualTo(code1);
        send(post(BASE), maker, body(fb, "T-1")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SPEC_CONTENT_INVALID"));
        send(post(BASE), maker, body(UUID.randomUUID(), code2)).andExpect(status().isNotFound());
    }

    @Test
    void draftsAreEditedOnlyByTheirAuthor() throws Exception {
        UUID id = create(maker, fa, code1);
        send(put(BASE + "/{id}", id), checker, body(fa, code1)).andExpect(status().isForbidden());
        send(put(BASE + "/{id}", id), maker, body(fa, code1).replace("Jl. Contoh 1", "Jl. Baru 2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.addressLines[0]").value("Jl. Baru 2"));
        submit(id, maker);
        send(put(BASE + "/{id}", id), maker, body(fa, code1)).andExpect(status().isConflict());
    }

    @Test
    void rejectNeedsANoteAndReturnsTheProfileToDraft() throws Exception {
        UUID id = create(maker, fa, code1);
        submit(id, maker);
        send(post(BASE + "/{id}/reject", id), checker, "{\"note\":\" \"}").andExpect(status().is4xxClientError());
        send(post(BASE + "/{id}/reject", id), checker, "{\"note\":\"Wrong certificate number\"}").andExpect(status().isOk());
        assertThat(statuses(fa)).containsExactly("DRAFT");
    }

    @Test
    void aViewerSeesOnlyFactoriesInScopeAndCannotWrite() throws Exception {
        create(maker, fa, code1);
        create(maker, fb, code2);
        send(get(BASE), viewerA, null).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].plantCode").value(code1));
        send(get(BASE).param("factoryId", fb.toString()), viewerA, null).andExpect(status().isNotFound());
        send(post(BASE), viewerA, body(fa, code2)).andExpect(status().isForbidden());
        String all = send(get(BASE), maker, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var rows = JsonMapper.builder().build().readTree(all);
        int inA = 0, inB = 0;
        for (var row : rows) {
            if (fa.toString().equals(row.path("factoryId").asText())) inA++;
            if (fb.toString().equals(row.path("factoryId").asText())) inB++;
        }
        assertThat(inA).isEqualTo(1);
        assertThat(inB).isEqualTo(1);
    }
}
