-- Food pivot: immutable CalculationTrace (every rule run, audit-ready).
create table engine.calculation_trace (
    id                 uuid primary key,
    factory_id         uuid not null,
    rule_code          text not null,
    profile_id         uuid not null references engine.process_profile(id),
    profile_version    int not null,
    subject_type       text not null,
    subject_id         uuid not null,
    inputs             jsonb not null,
    steps              jsonb not null,
    metrics            jsonb not null,
    flags              jsonb not null,
    cost_impact        numeric(18, 4),
    cost_currency      char(3),
    device_time        timestamptz not null,
    server_received_at timestamptz not null,
    created_by         uuid
);

create index ix_calc_trace_subject on engine.calculation_trace (factory_id, subject_type, subject_id);
create index ix_calc_trace_profile on engine.calculation_trace (profile_id);

create function engine.forbid_trace_mutation() returns trigger language plpgsql as $$
begin
    raise exception 'engine.calculation_trace is append-only';
end;
$$;

create trigger trg_calc_trace_append_only
    before update or delete on engine.calculation_trace
    for each row execute function engine.forbid_trace_mutation();

create trigger trg_calc_trace_no_truncate
    before truncate on engine.calculation_trace
    for each statement execute function engine.forbid_trace_mutation();
