package com.sbn.approval;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.PostgresIT;
import com.sbn.support.TestDecoderConfig;
import com.sbn.support.TestUsers;
import com.sbn.support.TestUsers.User;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
@Import(TestDecoderConfig.class)
class NamedRoleApproverIT extends PostgresIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    UUID fa, fb, wa1, item, qaRole, plantRole;
    User admin, requester, qa, otherQa, plant, qaElsewhere;

    @BeforeEach
    void fixture() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID org = UUID.randomUUID();
        UUID le = UUID.randomUUID();
        jdbc.update("insert into org.organization(id, code, name) values (?, ?, 'O')", org, "NO" + tag);
        jdbc.update("insert into org.legal_entity(id, organization_id, code, name) values (?, ?, ?, 'LE')", le, org, "NL" + tag);
        fa = UUID.randomUUID();
        fb = UUID.randomUUID();
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FA')", fa, org, le, "NA" + tag);
        jdbc.update("insert into org.factory(id, organization_id, legal_entity_id, code, name) values (?, ?, ?, ?, 'FB')", fb, org, le, "NB" + tag);
        wa1 = UUID.randomUUID();
        jdbc.update("insert into org.warehouse(id, factory_id, code, name) values (?, ?, 'WA1', 'W')", wa1, fa);
        item = UUID.randomUUID();
        jdbc.update("insert into item.item(id, code, name, kind, base_uom) values (?, ?, 'Named Item', 'FINISHED_GOOD', 'PCS')",
                item, "NI" + tag);
        jdbc.update("insert into item.item_factory(id, item_id, factory_id, active) values (?, ?, ?, true)", UUID.randomUUID(), item, fa);

        qaRole = role("QA" + tag);
        plantRole = role("PL" + tag);
        admin = TestUsers.create(jdbc, "SUPER_ADMIN", "ORG", null);
        requester = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", fa);
        qa = withRole(qaRole, fa);
        otherQa = withRole(qaRole, fa);
        plant = withRole(plantRole, fa);
        qaElsewhere = withRole(qaRole, fb);
    }

    private UUID role(String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into iam.role(id, code, name) values (?, ?, ?)", id, code, code);
        return id;
    }

    /** A user who can view approvals at the factory and holds one extra role there. */
    private User withRole(UUID roleId, UUID factoryId) {
        User u = TestUsers.create(jdbc, "FACTORY_MANAGER", "FACTORY", factoryId);
        grant(u.profileId(), roleId, factoryId);
        return u;
    }

    private void grant(UUID profileId, UUID roleId, UUID factoryId) {
        jdbc.update("insert into iam.staff_scope_grant(id, staff_profile_id, role_id, scope_type, scope_id) values (?, ?, ?, 'FACTORY', ?)",
                UUID.randomUUID(), profileId, roleId, factoryId);
    }

    private static UUID firstId(String json) {
        return UUID.fromString(json.replaceAll("(?s).*?\"id\":\"([0-9a-f-]{36})\".*", "$1"));
    }

    /** Activates a one-step NAMED policy for this factory, submits an adjustment and returns the request id. */
    private UUID submit(String mode, UUID... roles) throws Exception {
        String approvers = java.util.Arrays.stream(roles).map(r -> "{\"roleId\":\"" + r + "\"}").collect(Collectors.joining(","));
        String policy = """
                {"docType":"ADJUSTMENT","name":"Named %s","version":1,"scopeType":"FACTORY","scopeId":"%s","allowSameApprover":false,
                 "steps":[{"stepNo":1,"name":"Named","mode":"%s","approverScopeRule":"NAMED","minApprovals":1,"approvers":[%s]}]}"""
                .formatted(fa, fa, mode, approvers);
        UUID policyId = firstId(mvc.perform(post("/api/v1/approval-policies").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(policy))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        mvc.perform(post("/api/v1/approval-policies/" + policyId + "/activate").header("Authorization", admin.bearer()))
                .andExpect(status().isOk());
        String body = "{\"warehouseId\":\"%s\",\"reason\":\"named\",\"lines\":[{\"itemId\":\"%s\",\"qtyDelta\":5,\"uom\":\"PCS\"}]}"
                .formatted(wa1, item);
        UUID adj = firstId(mvc.perform(post("/api/v1/adjustments").header("Authorization", requester.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        mvc.perform(post("/api/v1/adjustments/" + adj + "/submit").header("Authorization", requester.bearer()))
                .andExpect(status().isOk());
        return firstId(mvc.perform(get("/api/v1/approvals").param("docType", "ADJUSTMENT").param("docId", adj.toString())
                        .header("Authorization", requester.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions approve(UUID requestId, User user) throws Exception {
        return mvc.perform(post("/api/v1/approvals/" + requestId + "/approve")
                .header("Authorization", user.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString()));
    }

    @Test
    void aRoleHolderCanApprove() throws Exception {
        UUID req = submit("SEQUENTIAL", qaRole);
        approve(req, qa).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void aHolderInAnotherFactoryCannot() throws Exception {
        UUID req = submit("SEQUENTIAL", qaRole);
        approve(req, qaElsewhere).andExpect(status().isForbidden());
    }

    @Test
    void aRoleHolderWhoSubmittedCannot() throws Exception {
        grant(requester.profileId(), qaRole, fa);
        UUID req = submit("SEQUENTIAL", qaRole);
        approve(req, requester).andExpect(status().isForbidden());
    }

    @Test
    void parallelAllWaitsForEveryRole() throws Exception {
        UUID req = submit("PARALLEL_ALL", qaRole, plantRole);
        approve(req, qa).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        approve(req, plant).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void twoHoldersOfOneRoleDoNotFillASecondRole() throws Exception {
        UUID req = submit("PARALLEL_ALL", qaRole, plantRole);
        approve(req, qa).andExpect(status().isOk());
        approve(req, otherQa).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void theInboxListsItForRoleHoldersOnly() throws Exception {
        UUID req = submit("SEQUENTIAL", qaRole);
        mvc.perform(get("/api/v1/approvals/inbox").header("Authorization", qa.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].id", hasItem(req.toString())));
        mvc.perform(get("/api/v1/approvals/inbox").header("Authorization", plant.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].id", not(hasItem(req.toString()))));
    }
}
