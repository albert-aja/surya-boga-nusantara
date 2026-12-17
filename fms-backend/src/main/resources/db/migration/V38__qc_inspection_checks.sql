-- Food pivot: engine-backed checks (AQL, water activity) recorded against an incoming inspection.
create table qc.inspection_check (
    id            uuid primary key,
    inspection_id uuid not null references qc.inspection(id),
    rule_code     text not null,
    trace_id      uuid not null references engine.calculation_trace(id),
    flag_codes    text not null,
    blocking      boolean not null,
    created_at    timestamptz not null default now()
);
create index ix_inspection_check_inspection on qc.inspection_check (inspection_id);
