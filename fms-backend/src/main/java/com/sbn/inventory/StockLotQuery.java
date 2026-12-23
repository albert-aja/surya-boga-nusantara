package com.sbn.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Public inventory view of lots with available stock in one warehouse, for modules such as cold chain. */
public interface StockLotQuery {

    /** {@code firstStockInAt} is the earliest positive ledger movement of the lot in that warehouse (lot creation time if none). */
    record LotStock(UUID lotId, String lotNo, Instant manufacturedAt, Instant expiresAt, BigDecimal availableBase, Instant firstStockInAt) { }

    /** AVAILABLE, non-expired lots of the item with unreserved stock above zero in the warehouse, ordered by lot number. */
    List<LotStock> availableLots(UUID factoryId, UUID warehouseId, UUID itemId);
}
