package com.sbn.engine.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/** Needs Docker (Testcontainers). */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class ProfileApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcessProfileService profiles;

    UUID fa;
    User maker, checker, viewer;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OPR" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LEPR" + tag);
        fa = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FP" + tag);
        maker = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        checker = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
    }

    private String body() {
        return """
                {"factoryId":"%s","ruleCode":"AQL_SAMPLING","effectiveFrom":"%s","params":{"acceptMaxDefectPct":2.0,"conditionalMaxDefectPct":4.0}}"""
                .formatted(fa, LocalDate.now());
    }

    @Test
    void createSubmitApproveActivatesProfileAndMakerCannotApproveOwn() throws Exception {
        String res = mvc.perform(post("/api/v1/engine/profiles").header("Authorization", maker.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonMapper.builder().build().readTree(res).get("id").asText());

        mvc.perform(post("/api/v1/engine/profiles/{id}/submit", id).header("Authorization", maker.bearer()))
                .andExpect(status().isOk());
        UUID requestId = jdbc.queryForObject(
                "select id from approval.request where doc_type = 'PROCESS_PROFILE' and doc_id = ?", UUID.class, id);

        mvc.perform(post("/api/v1/approvals/{id}/approve", requestId).header("Authorization", maker.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/v1/approvals/{id}/approve", requestId).header("Authorization", checker.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isOk());
        assertThat(profiles.find(id).getStatus()).isEqualTo(ProfileStatus.ACTIVE);
    }

    @Test
    void userWithoutProfileManageGets403() throws Exception {
        mvc.perform(post("/api/v1/engine/profiles").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isForbidden());
    }

    @Test
    void listsProfileRuleCatalog() throws Exception {
        mvc.perform(get("/api/v1/engine/profiles/rules").header("Authorization", viewer.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(19))
                .andExpect(jsonPath("$[?(@.code=='NET_WEIGHT')].requiresItem").value(true))
                .andExpect(jsonPath("$[?(@.code=='Q10_SHELF_LIFE')].paramFields[?(@.key=='q10')].max").value(10))
                .andExpect(jsonPath("$[?(@.code=='Q10_SHELF_LIFE')].paramFields[?(@.key=='q10')].bound").value("POSITIVE"));

        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        jdbc.update("insert into iam.role(id, code, name, system_role) values (?, ?, 'No perms', false)", UUID.randomUUID(), "NOP_" + tag);
        User nobody = TestUsers.create(jdbc, "NOP_" + tag, "FACTORY", fa);
        mvc.perform(get("/api/v1/engine/profiles/rules").header("Authorization", nobody.bearer()))
                .andExpect(status().isForbidden());
    }
}
