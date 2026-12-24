-- Flat print P3: which approved art a work order was released with, and which art is printed on a packaging lot.
-- References to work orders, lots and factories are plain uuids (no foreign keys across modules).
create table packaging.wo_spec_pin (
    wo_id            uuid primary key,
    kind             varchar(10) not null check (kind in ('CONVERSION', 'PACKING')),
    spec_id          uuid not null references packaging.spec(id),
    spec_version_id  uuid not null references packaging.spec_version(id),
    plant_factory_id uuid not null,
    plant_code       varchar(8) not null,
    pinned_by        uuid,
    pinned_at        timestamptz not null default now()
);

create table packaging.lot_spec (
    lot_id          uuid primary key,
    spec_version_id uuid not null references packaging.spec_version(id),
    plant_code      varchar(8) not null,
    source          varchar(10) not null check (source in ('CONVERSION', 'SUPPLIER')),
    wo_id           uuid,
    recorded_by     uuid,
    recorded_at     timestamptz not null default now()
);

-- Whoever may see work orders, or releases lots, may see the art they carry.
insert into iam.role_permission(role_id, permission_code)
    select distinct role_id, 'PACKAGING_VIEW' from iam.role_permission where permission_code in ('WO_VIEW', 'QA_RELEASE')
    on conflict do nothing;
