package com.sbn.packing;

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

/** Needs Docker (Testcontainers). Edge behavior of the packing endpoints; logic is covered by the unit tests. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class PackingApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, viewer;

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "ORG", null);
    }

    private String netWeight(String samples) {
        return "{\"factoryId\":\"" + UUID.randomUUID() + "\",\"sampleWeightsG\":" + samples + ",\"deviceTime\":\"" + Instant.now() + "\"}";
    }

    private org.springframework.test.web.servlet.ResultActions send(User u, String body) throws Exception {
        return mvc.perform(post("/api/v1/packing/lots/{id}/checks/net-weight", UUID.randomUUID())
                .header("Authorization", u.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void viewerCannotRecordChecks() throws Exception {
        send(viewer, netWeight("[500]")).andExpect(status().isForbidden());
    }

    @Test
    void unknownLotIs404() throws Exception {
        send(admin, netWeight("[500]")).andExpect(status().isNotFound());
    }

    @Test
    void emptySamplesIs400WithFieldErrors() throws Exception {
        send(admin, netWeight("[]")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors").isNotEmpty());
    }

    private org.springframework.test.web.servlet.ResultActions release(User u) throws Exception {
        return mvc.perform(post("/api/v1/packing/lots/{id}/qa-release", UUID.randomUUID())
                .header("Authorization", u.bearer()).header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"factoryId\":\"" + UUID.randomUUID() + "\",\"note\":\"QA reviewed the batch record\"}"));
    }

    @Test
    void viewerCannotQaRelease() throws Exception {
        release(viewer).andExpect(status().isForbidden());
    }

    @Test
    void qaReleaseOfUnknownLotIs404() throws Exception {
        release(admin).andExpect(status().isNotFound());
    }
}
