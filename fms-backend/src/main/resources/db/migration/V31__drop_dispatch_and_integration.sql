-- Food factory pivot: no dispatch/shipments, no partner integration (spec 2026-12-17).
-- Plain drops: platform has no production data.

drop table if exists inv.shipment_line_serial cascade;
drop table if exists inv.shipment_line cascade;
drop table if exists inv.shipment_pallet cascade;
drop table if exists inv.shipment cascade;
drop table if exists inv.ship_to_party cascade;
alter table inv.pallet_movement drop column if exists shipment_id;

drop schema if exists integ cascade;

delete from iam.role_permission
 where permission_code in ('SHIP_VIEW', 'SHIP_MANAGE', 'SHIP_DISPATCH', 'SHIP_INTERCOMPANY', 'INTEG_VIEW', 'INTEG_MANAGE');
delete from iam.permission
 where code in ('SHIP_VIEW', 'SHIP_MANAGE', 'SHIP_DISPATCH', 'SHIP_INTERCOMPANY', 'INTEG_VIEW', 'INTEG_MANAGE');
