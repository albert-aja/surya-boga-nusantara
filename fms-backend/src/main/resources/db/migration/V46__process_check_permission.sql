-- Food pivot: permissions to run process-rule checks and to read their traces.
insert into iam.permission(code, description) values
    ('PROCESS_CHECK', 'Run process rule checks (pasteurization, cooling, freezing, frying oil, brine, seasoning, Pearson, fermentation, CIP)'),
    ('PROCESS_VIEW', 'View process rule check results and the list of process rules');

insert into iam.role_permission(role_id, permission_code)
    select r.id, 'PROCESS_CHECK' from iam.role r where r.code in ('SUPER_ADMIN', 'FACTORY_MANAGER');
insert into iam.role_permission(role_id, permission_code)
    select r.id, 'PROCESS_VIEW' from iam.role r where r.code in ('SUPER_ADMIN', 'FACTORY_MANAGER', 'VIEWER');
