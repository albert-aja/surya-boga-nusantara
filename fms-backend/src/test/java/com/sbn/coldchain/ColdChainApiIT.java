package com.sbn.coldchain;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** Needs Docker (Testcontainers). Edge behavior of the cold-chain endpoints; logic is covered by the unit tests. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class ColdChainApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, viewer;

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "ORG", null);
    }

    private org.springframework.test.web.servlet.ResultActions add(User u, String body) throws Exception {
        return mvc.perform(post("/api/v1/cold-chain/warehouses/{id}/readings", UUID.randomUUID())
                .header("Authorization", u.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void viewerCannotRecordReadings() throws Exception {
        add(viewer, "{\"factoryId\":\"" + UUID.randomUUID() + "\",\"measuredAt\":\"" + Instant.now() + "\",\"tempC\":4}")
                .andExpect(status().isForbidden());
    }

    @Test
    void warehouseOutsideScopeIs404() throws Exception {
        add(admin, "{\"factoryId\":\"" + UUID.randomUUID() + "\",\"measuredAt\":\"" + Instant.now() + "\",\"tempC\":4}")
                .andExpect(status().isNotFound());
    }

    @Test
    void missingTemperatureIs400() throws Exception {
        add(admin, "{\"factoryId\":\"" + UUID.randomUUID() + "\",\"measuredAt\":\"" + Instant.now() + "\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void viewerCannotAssessButCanBeRefusedFefoOutsideScope() throws Exception {
        mvc.perform(post("/api/v1/cold-chain/lots/{id}/assessment", UUID.randomUUID())
                        .header("Authorization", viewer.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"factoryId\":\"" + UUID.randomUUID() + "\",\"warehouseId\":\"" + UUID.randomUUID() + "\",\"deviceTime\":\"" + Instant.now() + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/cold-chain/fefo")
                        .header("Authorization", admin.bearer())
                        .param("factoryId", UUID.randomUUID().toString()).param("warehouseId", UUID.randomUUID().toString())
                        .param("itemId", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound());
    }
}
