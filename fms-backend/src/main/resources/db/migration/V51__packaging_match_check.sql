-- The packaging match is a third pack check, next to net weight and MAP.
alter table pack.pack_check alter column check_type type varchar(20);
alter table pack.pack_check drop constraint pack_check_check_type_check;
alter table pack.pack_check add constraint pack_check_check_type_check check (check_type in ('NET_WEIGHT', 'MAP', 'PACKAGING_MATCH'));
