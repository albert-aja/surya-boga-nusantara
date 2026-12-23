-- Overriding a Halal hold takes two people: one requests, a different one approves.
alter table compliance.lot_hold
    add column override_requested_by uuid,
    add column override_requested_at timestamptz;
