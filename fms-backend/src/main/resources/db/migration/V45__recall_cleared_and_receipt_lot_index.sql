-- Recall findings found not to be affected can be CLEARED (they no longer hold the lot), and lot lookups on receipt lines get an index.
alter table qc.recall_finding drop constraint recall_finding_status_check;
alter table qc.recall_finding add constraint recall_finding_status_check
    check (status in ('FOUND', 'QUARANTINED', 'RETURNED', 'REPLACED', 'DISPOSED', 'CLEARED'));

create index ix_goods_receipt_line_lot on proc.goods_receipt_line (lot_id) where lot_id is not null;
