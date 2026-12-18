package com.pms.qc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.support.PostgresIT;
import com.pms.support.TestUsers;
import com.pms.support.TestUsers.User;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Needs Docker (Testcontainers). Edge behavior of the blast-radius endpoint; the planning logic is unit-tested. */
@org.springframework.context.annotation.Import(com.pms.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class RecallBlastRadiusApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, viewer;

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "ORG", null);
    }

    @Test
    void viewerCannotSpreadARecall() throws Exception {
        mvc.perform(post("/api/v1/qc/recalls/{id}/trace-blast-radius", UUID.randomUUID()).header("Authorization", viewer.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
    }

    @Test
    void unknownRecallIs404() throws Exception {
        mvc.perform(post("/api/v1/qc/recalls/{id}/trace-blast-radius", UUID.randomUUID()).header("Authorization", admin.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
    }
}
