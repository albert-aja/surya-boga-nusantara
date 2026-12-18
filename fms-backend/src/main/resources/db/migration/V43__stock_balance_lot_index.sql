-- Lookups by lot (which factories hold it, release blockers) were sequential scans of stock_balance.
create index ix_stock_balance_lot on inv.stock_balance (lot_id) where lot_id is not null;
