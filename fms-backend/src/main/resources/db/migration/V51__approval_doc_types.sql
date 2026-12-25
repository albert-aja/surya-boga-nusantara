-- Six more document types approve through the shared engine; each default policy mirrors today's permission.
insert into approval.policy(id, doc_type, name, version, status, scope_type, scope_id, allow_same_approver) values
    ('a4000000-0000-0000-0000-000000000009', 'NCR', 'Default NCR Approval', 1, 'ACTIVE', 'ORG', null, false),
    ('a4000000-0000-0000-0000-000000000010', 'SUPPLIER_RETURN', 'Default Supplier Return Approval', 1, 'ACTIVE', 'ORG', null, false),
    ('a4000000-0000-0000-0000-000000000011', 'COST_RATE', 'Default Cost Rate Approval', 1, 'ACTIVE', 'ORG', null, false),
    ('a4000000-0000-0000-0000-000000000012', 'OVERHEAD_RULE', 'Default Overhead Rule Approval', 1, 'ACTIVE', 'ORG', null, false),
    ('a4000000-0000-0000-0000-000000000013', 'STANDARD_REVISION', 'Default Standard Cost Approval', 1, 'ACTIVE', 'ORG', null, false),
    ('a4000000-0000-0000-0000-000000000014', 'COST_ADJUSTMENT', 'Default Cost Adjustment Approval', 1, 'ACTIVE', 'ORG', null, false);

insert into approval.policy_step(id, policy_id, step_no, name, mode, approver_permission, approver_scope_rule, min_approvals, condition) values
    ('b4000000-0000-0000-0000-000000000009', 'a4000000-0000-0000-0000-000000000009', 1, 'NCR Approval', 'SEQUENTIAL', 'QC_NCR_APPROVE', 'DOCUMENT_LOCATION', 1, null),
    ('b4000000-0000-0000-0000-000000000010', 'a4000000-0000-0000-0000-000000000010', 1, 'Supplier Return Approval', 'SEQUENTIAL', 'PROC_APPROVE', 'DOCUMENT_LOCATION', 1, null),
    ('b4000000-0000-0000-0000-000000000011', 'a4000000-0000-0000-0000-000000000011', 1, 'Cost Rate Approval', 'SEQUENTIAL', 'COST_STD_APPROVE', 'DOCUMENT_LOCATION', 1, null),
    ('b4000000-0000-0000-0000-000000000012', 'a4000000-0000-0000-0000-000000000012', 1, 'Overhead Rule Approval', 'SEQUENTIAL', 'COST_STD_APPROVE', 'DOCUMENT_LOCATION', 1, null),
    ('b4000000-0000-0000-0000-000000000013', 'a4000000-0000-0000-0000-000000000013', 1, 'Standard Cost Approval', 'SEQUENTIAL', 'COST_STD_APPROVE', 'DOCUMENT_LOCATION', 1, null),
    ('b4000000-0000-0000-0000-000000000014', 'a4000000-0000-0000-0000-000000000014', 1, 'Cost Adjustment Approval', 'SEQUENTIAL', 'COST_ADJUST_APPROVE', 'DOCUMENT_LOCATION', 1, null);
