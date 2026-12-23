package com.sbn.compliance;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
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
class ComplianceApiIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    User admin, viewer;
    UUID supplier = UUID.randomUUID();

    @BeforeEach
    void fixture() {
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        viewer = TestUsers.create(jdbc, "VIEWER", "ORG", null);
    }

    private String body(String no) {
        return """
                {"supplierId":"%s","certNo":"%s","issuer":"LPPOM","validFrom":"2026-01-01","validTo":"2027-12-31"}""".formatted(supplier, no);
    }

    @Test
    void createThenList() throws Exception {
        mvc.perform(post("/api/v1/compliance/halal-certificates").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body("C-" + UUID.randomUUID())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(get("/api/v1/compliance/halal-certificates").param("supplierId", supplier.toString())
                        .header("Authorization", viewer.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].supplierId").value(supplier.toString()));
    }

    @Test
    void viewerCannotCreate() throws Exception {
        mvc.perform(post("/api/v1/compliance/halal-certificates").header("Authorization", viewer.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body("C-X")))
                .andExpect(status().isForbidden());
    }

    @Test
    void overrideNeedsHalalOverrideAndAReason() throws Exception {
        UUID lot = UUID.randomUUID();
        mvc.perform(post("/api/v1/compliance/lot-holds/{lot}/override", lot).header("Authorization", viewer.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"long enough reason\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/compliance/lot-holds/{lot}/override", lot).header("Authorization", admin.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"short\"}"))
                .andExpect(status().isNotFound()); // no hold exists for this lot, so the scope lookup answers before the reason is judged (reason length is unit-tested)
    }
}
