-- Food pivot: engine permissions. Granted to the same admin roles as other factory operations.
insert into iam.permission(code, description) values
    ('ENGINE_RUN',     'Run process rules (AQL, shelf-life, changeover) and write CalculationTrace records (per factory scope)'),
    ('PROFILE_MANAGE', 'Create and activate process profiles (org-wide)');

insert into iam.role_permission(role_id, permission_code)
    select r.id, p.code
      from iam.role r
      cross join (values ('ENGINE_RUN'), ('PROFILE_MANAGE')) as p(code)
     where r.code in ('SUPER_ADMIN', 'FACTORY_MANAGER');
