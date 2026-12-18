-- Food pivot: permission to read the lot genealogy graph.
insert into iam.permission(code, description) values
    ('TRACE_VIEW', 'View the lot genealogy graph (forward, backward, blast radius) for factories in scope');

insert into iam.role_permission(role_id, permission_code)
    select r.id, 'TRACE_VIEW' from iam.role r where r.code in ('SUPER_ADMIN', 'FACTORY_MANAGER', 'VIEWER');
