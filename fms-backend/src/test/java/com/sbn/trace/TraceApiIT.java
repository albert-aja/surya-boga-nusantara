package com.sbn.trace;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Needs Docker (Testcontainers). Edge behavior of the trace endpoints; graph logic is covered by unit tests. */
@org.springframework.context.annotation.Import(com.sbn.support.TestDecoderConfig.class)
@AutoConfigureMockMvc
class TraceApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, outsider;

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        outsider = TestUsers.create(jdbc, "VIEWER", "FACTORY", UUID.randomUUID());
    }

    @Test
    void unknownLotIs404() throws Exception {
        mvc.perform(get("/api/v1/trace/lots/{id}/graph", UUID.randomUUID()).header("Authorization", admin.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void directionIsCheckedAfterTheLotLookup() throws Exception {
        // the direction check runs after the lot lookup, so an unknown lot answers 404 first; the 422 itself is covered by TraceControllerUnitTest
        mvc.perform(get("/api/v1/trace/lots/graph").param("lotNo", "NOPE").param("direction", "SIDEWAYS")
                .header("Authorization", admin.bearer())).andExpect(status().isNotFound());
    }

    @Test
    void unknownLotNumberIs404() throws Exception {
        mvc.perform(get("/api/v1/trace/lots/graph").param("lotNo", "NO-SUCH-LOT").header("Authorization", admin.bearer()))
                .andExpect(status().isNotFound());
    }
}
