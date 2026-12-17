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

-- Once a profile leaves DRAFT its parameters are frozen and it cannot be deleted; only status may move.
-- Old traces point at (profile id, version), so the numbers they ran with must never change.
create function engine.guard_profile_change() returns trigger language plpgsql as $$
begin
    if tg_op = 'DELETE' then
        if old.status <> 'DRAFT' then
            raise exception 'engine.process_profile: only a DRAFT profile can be deleted';
        end if;
        return old;
    end if;
    if old.status <> 'DRAFT' and (
           new.params is distinct from old.params
        or new.effective_from is distinct from old.effective_from
        or new.rule_code is distinct from old.rule_code
        or new.factory_id is distinct from old.factory_id
        or new.item_id is distinct from old.item_id
        or new.version is distinct from old.version) then
        raise exception 'engine.process_profile: a non-DRAFT profile is frozen; create a new version';
    end if;
    return new;
end;
$$;

create trigger trg_process_profile_guard
    before update or delete on engine.process_profile
    for each row execute function engine.guard_profile_change();
