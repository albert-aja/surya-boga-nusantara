-- Food pivot: process profiles go live only through the shared approval engine (doc type PROCESS_PROFILE).
insert into iam.permission(code, description) values
    ('PROFILE_APPROVE', 'Approve or reject process profile activation (org-wide)'),
    ('PROFILE_VIEW',    'View process profiles (per factory scope)');

insert into iam.role_permission(role_id, permission_code)
    select r.id, p.code
      from iam.role r
      cross join (values ('PROFILE_APPROVE'), ('PROFILE_VIEW')) as p(code)
     where r.code = 'SUPER_ADMIN';

insert into iam.role_permission(role_id, permission_code)
    select r.id, 'PROFILE_VIEW' from iam.role r where r.code in ('FACTORY_MANAGER', 'VIEWER');

insert into approval.policy(id, doc_type, name, version, status, scope_type, scope_id, allow_same_approver) values
    ('a4000000-0000-0000-0000-000000000006', 'PROCESS_PROFILE', 'Default Process Profile Approval', 1, 'ACTIVE', 'ORG', null, false);

insert into approval.policy_step(id, policy_id, step_no, name, mode, approver_permission, approver_scope_rule, min_approvals, condition) values
    ('b4000000-0000-0000-0000-000000000006', 'a4000000-0000-0000-0000-000000000006', 1, 'Process Profile Approval', 'SEQUENTIAL', 'PROFILE_APPROVE', 'ORG', 1, null);
