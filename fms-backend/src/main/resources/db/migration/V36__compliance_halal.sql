-- Food pivot: Halal certificates, per-item Halal flag, and lot holds (operational level only).
create schema if not exists compliance;

create table compliance.halal_certificate (
    id          uuid primary key,
    supplier_id uuid not null,
    item_id     uuid,
    cert_no     varchar(60) not null,
    issuer      varchar(120) not null,
    valid_from  date not null,
    valid_to    date not null,
    status      varchar(10) not null check (status in ('ACTIVE', 'REVOKED')),
    created_at  timestamptz not null default now(),
    check (valid_to >= valid_from)
);
create unique index ux_halal_cert_supplier_no on compliance.halal_certificate (supplier_id, upper(cert_no));
create index ix_halal_cert_lookup on compliance.halal_certificate (supplier_id, status);

create table compliance.item_compliance (
    item_id        uuid primary key,
    halal_required boolean not null default false,
    updated_at     timestamptz not null default now()
);

create table compliance.lot_hold (
    id               uuid primary key,
    factory_id       uuid not null,
    lot_id           uuid not null unique,
    receipt_line_id  uuid,
    flag_codes       text not null,
    trace_id         uuid,
    status           varchar(12) not null check (status in ('OPEN', 'OVERRIDDEN')),
    override_reason  varchar(500),
    overridden_by    uuid,
    overridden_at    timestamptz,
    created_at       timestamptz not null default now()
);
create index ix_lot_hold_factory_status on compliance.lot_hold (factory_id, status);

insert into iam.permission(code, description) values
    ('HALAL_VIEW',     'View Halal certificates, item Halal flags and lot holds'),
    ('HALAL_MANAGE',   'Manage Halal certificates and item Halal flags (org-wide)'),
    ('HALAL_OVERRIDE', 'Override a Halal lot hold with a written reason');

insert into iam.role_permission(role_id, permission_code)
    select r.id, p.code
      from iam.role r
      cross join (values ('HALAL_VIEW'), ('HALAL_MANAGE'), ('HALAL_OVERRIDE')) as p(code)
     where r.code in ('SUPER_ADMIN', 'FACTORY_MANAGER');

insert into iam.role_permission(role_id, permission_code)
    select r.id, 'HALAL_VIEW' from iam.role r where r.code = 'VIEWER';
