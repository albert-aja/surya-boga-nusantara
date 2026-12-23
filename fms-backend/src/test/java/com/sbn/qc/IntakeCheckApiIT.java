package com.sbn.qc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Needs Docker (Testcontainers). Edge behavior of the check endpoints; the full receipt-to-QC flow is in IncomingQcFlowIT's pattern. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class IntakeCheckApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, viewer;

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "ORG", null);
    }

    private String aql(int sample) {
        return "{\"sampleSize\":" + sample + ",\"defectiveUnits\":0,\"deviceTime\":\"" + Instant.now() + "\"}";
    }

    @Test
    void unknownInspectionIs404() throws Exception {
        mvc.perform(post("/api/v1/qc/inspections/{id}/checks/aql", UUID.randomUUID()).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(aql(50)))
                .andExpect(status().isNotFound());
    }

    @Test
    void zeroSampleSizeIs400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/qc/inspections/{id}/checks/aql", UUID.randomUUID()).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(aql(0)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors").isNotEmpty());
    }

    @Test
    void viewerCannotRunChecks() throws Exception {
        mvc.perform(post("/api/v1/qc/inspections/{id}/checks/aql", UUID.randomUUID()).header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(aql(50)))
                .andExpect(status().isForbidden());
    }
}
