-- Food pivot: weight readings during a work-order operation, and engine check results for the step.
create table wo.wo_weight_reading (
    id           uuid primary key,
    wo_id        uuid not null references wo.work_order(id),
    operation_seq int not null,
    measured_at  timestamptz not null,
    weight_kg    numeric(14, 4) not null check (weight_kg > 0),
    recorded_by  uuid,
    created_at   timestamptz not null default now(),
    unique (wo_id, operation_seq, measured_at)
);
create index ix_wo_weight_reading_op on wo.wo_weight_reading (wo_id, operation_seq, measured_at);

create table wo.wo_step_check (
    id            uuid primary key,
    wo_id         uuid not null references wo.work_order(id),
    operation_seq int not null,
    rule_code     text not null,
    trace_id      uuid not null references engine.calculation_trace(id),
    flag_codes    text not null,
    created_at    timestamptz not null default now()
);
create index ix_wo_step_check_op on wo.wo_step_check (wo_id, operation_seq, created_at);

create function wo.forbid_reading_mutation() returns trigger language plpgsql as $$
begin
    raise exception 'wo process readings are append-only';
end;
$$;

create trigger trg_wo_weight_reading_append_only
    before update or delete on wo.wo_weight_reading
    for each row execute function wo.forbid_reading_mutation();

create trigger trg_wo_step_check_append_only
    before update or delete on wo.wo_step_check
    for each row execute function wo.forbid_reading_mutation();
