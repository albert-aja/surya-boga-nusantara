-- Food pivot: pack-out checks (net weight, MAP) per lot, and the QA release permission.
create schema if not exists pack;

create table pack.pack_check (
    id          uuid primary key,
    factory_id  uuid not null,
    lot_id      uuid not null,
    item_id     uuid not null,
    check_type  varchar(12) not null check (check_type in ('NET_WEIGHT', 'MAP')),
    trace_id    uuid not null references engine.calculation_trace(id),
    flag_codes  text not null,
    blocking    boolean not null,
    created_by  uuid,
    created_at  timestamptz not null default now()
);
create index ix_pack_check_lot on pack.pack_check (lot_id, check_type, created_at);

create function pack.forbid_check_mutation() returns trigger language plpgsql as $$
begin
    raise exception 'pack.pack_check is append-only';
end;
$$;

create trigger trg_pack_check_append_only
    before update or delete on pack.pack_check
    for each row execute function pack.forbid_check_mutation();

insert into iam.permission(code, description) values
    ('PACK_CHECK', 'Record pack-out net weight and MAP checks on a lot (per factory scope)'),
    ('QA_RELEASE', 'Release a quarantined finished-goods lot after QA review (per factory scope)');

insert into iam.role_permission(role_id, permission_code)
    select r.id, p.code
      from iam.role r
      cross join (values ('PACK_CHECK'), ('QA_RELEASE')) as p(code)
     where r.code in ('SUPER_ADMIN', 'FACTORY_MANAGER');
