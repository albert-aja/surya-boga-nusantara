-- A BPOM registration is judged against the production date of the lot, not the day of release.
alter table compliance.item_release_rule
    add column bpom_valid_from date,
    add column bpom_valid_until date;
