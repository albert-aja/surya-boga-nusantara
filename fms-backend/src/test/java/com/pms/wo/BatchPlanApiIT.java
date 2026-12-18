package com.pms.wo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.support.PostgresIT;
import com.pms.support.TestUsers;
import com.pms.support.TestUsers.User;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Needs Docker (Testcontainers). Edge behavior of the batch-plan endpoint; the logic is covered by BatchPlanServiceUnitTest. */
@org.springframework.context.annotation.Import(com.pms.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class BatchPlanApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, noRole;

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        noRole = TestUsers.create(jdbc, "VIEWER", "FACTORY", UUID.randomUUID());
    }

    private String body() {
        return "{\"baseItemId\":\"" + UUID.randomUUID() + "\",\"deviceTime\":\"" + Instant.now() + "\"}";
    }

    @Test
    void unknownWorkOrderIs404() throws Exception {
        mvc.perform(post("/api/v1/work-orders/{id}/batch-plan", UUID.randomUUID()).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isNotFound());
    }

    @Test
    void missingBaseItemIs400() throws Exception {
        mvc.perform(post("/api/v1/work-orders/{id}/batch-plan", UUID.randomUUID()).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"deviceTime\":\"" + Instant.now() + "\"}"))
                .andExpect(status().isBadRequest());
    }
}
