package com.sbn.approval;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.support.PostgresIT;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class ApprovalDocTypePolicyIT extends PostgresIT {

    @Autowired JdbcTemplate jdbc;

    @ParameterizedTest
    @CsvSource({"NCR,QC_NCR_APPROVE", "SUPPLIER_RETURN,PROC_APPROVE", "COST_RATE,COST_STD_APPROVE",
            "OVERHEAD_RULE,COST_STD_APPROVE", "STANDARD_REVISION,COST_STD_APPROVE", "COST_ADJUSTMENT,COST_ADJUST_APPROVE"})
    void eachNewDocTypeHasAnActiveOrgPolicy(String docType, String permission) {
        assertThat(jdbc.queryForList("""
                select s.approver_permission || ' ' || s.approver_scope_rule
                  from approval.policy p join approval.policy_step s on s.policy_id = p.id
                 where p.doc_type = ? and p.status = 'ACTIVE' and p.scope_type = 'ORG' and not p.allow_same_approver""",
                String.class, docType)).containsExactly(permission + " DOCUMENT_LOCATION");
    }
}
