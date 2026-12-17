-- Food pivot: versioned, effective-dated process profiles (rule parameters live here, not in code).
create schema if not exists engine;

create table engine.process_profile (
    id             uuid primary key default gen_random_uuid(),
    factory_id     uuid not null,
    rule_code      text not null,
    item_id        uuid,
    version        int not null check (version >= 1),
    effective_from date not null,
    status         varchar(10) not null check (status in ('DRAFT', 'ACTIVE', 'RETIRED')),
    params         jsonb not null default '{}'::jsonb,
    created_at     timestamptz not null default now()
);

create unique index ux_process_profile_version
    on engine.process_profile (factory_id, rule_code, coalesce(item_id, '00000000-0000-0000-0000-000000000000'::uuid), version);
create index ix_process_profile_lookup on engine.process_profile (factory_id, rule_code, status);
