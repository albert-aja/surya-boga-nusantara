-- Food pivot: warehouse temperature readings (a warehouse is the temperature zone) and cold-chain permissions.
create schema if not exists cold;

create table cold.zone_reading (
    id           uuid primary key,
    warehouse_id uuid not null,
    measured_at  timestamptz not null,
    temp_c       numeric(5, 2) not null check (temp_c between -80 and 60),
    source       varchar(20) not null default 'MANUAL',
    recorded_by  uuid,
    created_at   timestamptz not null default now(),
    unique (warehouse_id, measured_at)
);

create function cold.forbid_reading_mutation() returns trigger language plpgsql as $$
begin
    raise exception 'cold.zone_reading is append-only';
end;
$$;

create trigger trg_zone_reading_append_only
    before update or delete on cold.zone_reading
    for each row execute function cold.forbid_reading_mutation();

insert into iam.permission(code, description) values
    ('COLD_RECORD', 'Record warehouse temperature readings and run lot shelf-life assessments (per warehouse scope)'),
    ('COLD_VIEW',   'View warehouse temperature readings and the FEFO ranking (per warehouse scope)');

insert into iam.role_permission(role_id, permission_code)
    select r.id, p.code
      from iam.role r
      cross join (values ('COLD_RECORD'), ('COLD_VIEW')) as p(code)
     where r.code in ('SUPER_ADMIN', 'FACTORY_MANAGER');

insert into iam.role_permission(role_id, permission_code)
    select r.id, 'COLD_VIEW' from iam.role r where r.code = 'VIEWER';
