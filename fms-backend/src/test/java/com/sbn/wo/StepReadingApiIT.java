package com.sbn.wo;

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

/** Needs Docker (Testcontainers). Edge behavior of the reading endpoints; the in-progress flow is covered by StepReadingServiceUnitTest. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class StepReadingApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, viewer;

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "ORG", null);
    }

    private String body(String kg) {
        return "{\"weightKg\":" + kg + ",\"measuredAt\":\"" + Instant.now() + "\"}";
    }

    private org.springframework.test.web.servlet.ResultActions add(User u, String kg) throws Exception {
        return mvc.perform(post("/api/v1/work-orders/{id}/operations/10/weights", UUID.randomUUID())
                .header("Authorization", u.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(body(kg)));
    }

    @Test
    void unknownWorkOrderIs404() throws Exception {
        add(admin, "10.0").andExpect(status().isNotFound());
    }

    @Test
    void viewerCannotAddReadings() throws Exception {
        add(viewer, "10.0").andExpect(status().isForbidden());
    }

    @Test
    void zeroWeightIs400WithFieldErrors() throws Exception {
        add(admin, "0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors").isNotEmpty());
    }
}
