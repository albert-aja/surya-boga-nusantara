-- Food pivot: per-item release rules (BPOM metadata, QA release) for finished goods lots.
create table compliance.item_release_rule (
    item_id            uuid primary key,
    bpom_required      boolean not null default false,
    qa_release_required boolean not null default false,
    bpom_reg_no        varchar(40),
    batch_code_pattern varchar(200),
    updated_at         timestamptz not null default now()
);
