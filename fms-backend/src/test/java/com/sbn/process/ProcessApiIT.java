package com.sbn.process;

import static org.assertj.core.api.Assertions.assertThat;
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
class ProcessApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcessProfileService profiles;

    UUID fa, fb;
    User admin, viewer, outsider;

    private UUID factory(UUID org, UUID le, String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'F')", id, org, le, code);
        return id;
    }

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OPR" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LEPR" + tag);
        fa = factory(org, le, "FPA" + tag);
        fb = factory(org, le, "FPB" + tag);
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
        outsider = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fb);
        ProcessProfile p = profiles.create(fa, "BRINE", null, LocalDate.now().minusDays(1), Map.of("saltMinPct", 2.0));
        ProfileTestSupport.activate(profiles, p.getId());
    }

    private String body(UUID factory, String ruleCode, UUID subject) {
        String rule = ruleCode == null ? "" : "\"ruleCode\":\"" + ruleCode + "\",";
        return """
                {"factoryId":"%s",%s"subjectType":"LOT","subjectId":"%s","deviceTime":"%s","input":{"saltMassKg":1.9,"waterMassKg":90,"productWaterMassKg":8}}"""
                .formatted(factory, rule, subject, Instant.now());
    }

    @Test
    void checkRunsTracesAndReadsBack() throws Exception {
        UUID subject = UUID.randomUUID();
        mvc.perform(post("/api/v1/process/rule-checks").header("Authorization", admin.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body(fa, "BRINE", subject)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blocking").value(true))
                .andExpect(jsonPath("$.flags[0].code").value("UNDER_SALTED_SPOILAGE_RISK"));
        Integer rows = jdbc.queryForObject("select count(*) from engine.calculation_trace where subject_id = ? and rule_code = 'BRINE'", Integer.class, subject);
        assertThat(rows).isEqualTo(1);
        mvc.perform(get("/api/v1/process/rule-checks").header("Authorization", viewer.bearer())
                        .param("factoryId", fa.toString()).param("subjectType", "LOT").param("subjectId", subject.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].ruleCode").value("BRINE"));
    }

    @Test
    void aViewerCannotRunChecks() throws Exception {
        mvc.perform(post("/api/v1/process/rule-checks").header("Authorization", viewer.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body(fa, "BRINE", UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    @Test
    void aFactoryOutOfScopeIsNotFound() throws Exception {
        mvc.perform(post("/api/v1/process/rule-checks").header("Authorization", outsider.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body(fa, "BRINE", UUID.randomUUID())))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/process/rule-checks").header("Authorization", outsider.bearer())
                        .param("factoryId", fa.toString()).param("subjectType", "LOT").param("subjectId", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void aMissingRuleCodeIsABadRequest() throws Exception {
        mvc.perform(post("/api/v1/process/rule-checks").header("Authorization", admin.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body(fa, null, UUID.randomUUID())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsTheNineRulesWithFields() throws Exception {
        mvc.perform(get("/api/v1/process/rules").header("Authorization", viewer.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(9))
                .andExpect(jsonPath("$[?(@.code=='BRINE')].inputFields[?(@.key=='nitritePpm')].required").value(false))
                .andExpect(jsonPath("$[?(@.code=='BRINE')].inputFields[?(@.key=='saltMassKg')].type").value("NUMBER"))
                .andExpect(jsonPath("$[?(@.code=='BRINE')].paramFields[0].key").value("saltMinPct"))
                .andExpect(jsonPath("$[?(@.code=='PU_STERILITY')].inputFields[0].fields[0].type").value("DATETIME"));
    }
}
