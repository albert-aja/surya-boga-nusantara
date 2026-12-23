package com.sbn.engine;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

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
class EngineApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcessProfileService profiles;

    UUID fa;
    User admin, viewer;
    ProcessProfile profile;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID(), le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "OENG" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "LEENG" + tag);
        fa = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "FE" + tag);
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "FACTORY", fa);
        profile = profiles.create(fa, "AQL_SAMPLING", null, LocalDate.now().minusDays(1),
                Map.of("acceptMaxDefectPct", 2.0, "conditionalMaxDefectPct", 4.0));
        ProfileTestSupport.activate(profiles, profile.getId());
    }

    private String body(int sample, int defective) {
        return """
                {"factoryId":"%s","profileId":"%s","subjectId":"%s","sampleSize":%d,"defectiveUnits":%d,"deviceTime":"%s"}"""
                .formatted(fa, profile.getId(), UUID.randomUUID(), sample, defective, Instant.now());
    }

    @Test
    void aqlRunFlagsRejectedLotAndWritesTrace() throws Exception {
        mvc.perform(post("/api/v1/engine/run/aql").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body(50, 3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags[0].code").value("LOT_REJECTED_RETURN"));
        Integer rows = jdbc.queryForObject(
                "select count(*) from engine.calculation_trace where profile_id = ? and rule_code = 'AQL_SAMPLING'",
                Integer.class, profile.getId());
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void userWithoutEngineRunGets403() throws Exception {
        mvc.perform(post("/api/v1/engine/run/aql").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body(50, 3)))
                .andExpect(status().isForbidden());
    }

    @Test
    void zeroSampleSizeIsBadRequestWithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/engine/run/aql").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body(0, 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());
    }
}
