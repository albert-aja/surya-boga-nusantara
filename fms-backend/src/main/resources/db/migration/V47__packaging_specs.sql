-- Flat print P2a: packaging specs and plant print profiles, both versioned and approved through the shared approval engine.
-- References to item, factory and approval documents are plain uuids (no foreign keys across modules), as in compliance.
create schema if not exists packaging;

create table packaging.spec (
    id                 uuid primary key,
    item_id            uuid not null,
    packaging_item_id  uuid,
    market             varchar(12) not null check (market ~ '^(DOMESTIC_ID|EXPORT_[A-Z]{2})$'),
    current_version_id uuid,
    created_by         uuid,
    created_at         timestamptz not null default now(),
    updated_at         timestamptz not null default now(),
    version            bigint not null default 0,
    unique (item_id, market)
);

create table packaging.spec_version (
    id            uuid primary key,
    spec_id       uuid not null references packaging.spec(id),
    version_no    int not null,
    status        varchar(12) not null check (status in ('DRAFT', 'IN_REVIEW', 'ACTIVE', 'SUPERSEDED', 'RETIRED')),
    sample        boolean not null default false,
    content       jsonb not null,
    effective_from date not null,
    created_by    uuid not null,
    submitted_by  uuid,
    approved_by   uuid,
    decided_at    timestamptz,
    decision_note varchar(500),
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now(),
    version       bigint not null default 0,
    unique (spec_id, version_no)
);
-- At most one ACTIVE version per spec, enforced by the database as well as the service.
create unique index ux_spec_one_active on packaging.spec_version (spec_id) where status = 'ACTIVE';

create table packaging.plant_profile (
    id                    uuid primary key,
    factory_id            uuid not null,
    plant_code            varchar(8) not null check (plant_code ~ '^[A-Z]{2,8}$'),
    version_no            int not null,
    status                varchar(12) not null check (status in ('DRAFT', 'IN_REVIEW', 'ACTIVE', 'SUPERSEDED', 'RETIRED')),
    sample                boolean not null default false,
    company_name          varchar(150) not null,
    address_lines         jsonb not null,
    halal_cert_id         varchar(60),
    shared_line_allergens jsonb not null,
    effective_from        date not null,
    created_by            uuid not null,
    submitted_by          uuid,
    approved_by           uuid,
    decided_at            timestamptz,
    decision_note         varchar(500),
    created_at            timestamptz not null default now(),
    updated_at            timestamptz not null default now(),
    version               bigint not null default 0,
    unique (factory_id, version_no)
);
create unique index ux_plant_one_active_per_factory on packaging.plant_profile (factory_id) where status = 'ACTIVE';
create unique index ux_plant_code_one_active on packaging.plant_profile (plant_code) where status = 'ACTIVE';

insert into iam.permission(code, description) values
    ('PACKAGING_VIEW',    'View packaging specs, plant print profiles and pack proofs'),
    ('PACKAGING_MANAGE',  'Create and edit packaging spec and plant print profile drafts, submit for review (organization-wide)'),
    ('PACKAGING_APPROVE', 'Approve, reject or retire packaging specs and plant print profiles (organization-wide; never your own submission)');

insert into iam.role_permission(role_id, permission_code)
    select r.id, p.code
      from iam.role r
      cross join (values ('PACKAGING_VIEW'), ('PACKAGING_MANAGE'), ('PACKAGING_APPROVE')) as p(code)
     where r.code = 'SUPER_ADMIN';

insert into iam.role_permission(role_id, permission_code)
    select r.id, 'PACKAGING_VIEW' from iam.role r where r.code in ('FACTORY_MANAGER', 'VIEWER');

insert into approval.policy(id, doc_type, name, version, status, scope_type, scope_id, allow_same_approver) values
    ('a4000000-0000-0000-0000-000000000007', 'PACKAGING_SPEC', 'Default Packaging Spec Approval', 1, 'ACTIVE', 'ORG', null, false),
    ('a4000000-0000-0000-0000-000000000008', 'PLANT_PRINT_PROFILE', 'Default Plant Print Profile Approval', 1, 'ACTIVE', 'ORG', null, false);

insert into approval.policy_step(id, policy_id, step_no, name, mode, approver_permission, approver_scope_rule, min_approvals, condition) values
    ('b4000000-0000-0000-0000-000000000007', 'a4000000-0000-0000-0000-000000000007', 1, 'Packaging Spec Approval', 'SEQUENTIAL', 'PACKAGING_APPROVE', 'ORG', 1, null),
    ('b4000000-0000-0000-0000-000000000008', 'a4000000-0000-0000-0000-000000000008', 1, 'Plant Print Profile Approval', 'SEQUENTIAL', 'PACKAGING_APPROVE', 'ORG', 1, null);
