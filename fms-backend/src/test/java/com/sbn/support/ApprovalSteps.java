package com.sbn.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sbn.support.TestUsers.User;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** The shared-approval side of a document, for module API tests. */
public record ApprovalSteps(MockMvc mvc, JdbcTemplate jdbc) {

    /** Status of the document's newest request, or "NONE". */
    public String requestStatus(String docType, Object docId) {
        return jdbc.queryForList("select status from approval.request where doc_type = ? and doc_id = ?::uuid "
                + "order by requested_at desc limit 1", String.class, docType, docId.toString())
                .stream().findFirst().orElse("NONE");
    }

    /** Leaves the document as if it had been submitted before its type joined the engine. */
    public void forget(String docType, Object docId) {
        jdbc.update("update approval.request set doc_id = gen_random_uuid() where doc_type = ? and doc_id = ?::uuid",
                docType, docId.toString());
    }

    public void approveFromInbox(String docType, Object docId, User user) throws Exception {
        act(docType, docId, user, "approve");
    }

    public void cancel(String docType, Object docId, User user) throws Exception {
        act(docType, docId, user, "cancel");
    }

    private void act(String docType, Object docId, User user, String action) throws Exception {
        UUID request = jdbc.queryForObject("select id from approval.request where doc_type = ? and doc_id = ?::uuid "
                + "and status = 'PENDING'", UUID.class, docType, docId.toString());
        mvc.perform(post("/api/v1/approvals/" + request + "/" + action)
                        .header("Authorization", user.bearer())
                        .header("Idempotency-Key", UUID.randomUUID().toString()))
                .andExpect(status().isOk());
    }
}
