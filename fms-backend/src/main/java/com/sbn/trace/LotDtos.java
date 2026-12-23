package com.sbn.trace;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** JSON shapes of the lot page read model. */
final class LotDtos {

    record Header(UUID id, UUID itemId, String itemCode, String itemName, String lotNo, String supplierLotNo,
                  Instant manufacturedAt, Instant expiresAt, String origin, String status) { }

    record Compliance(boolean halalRequired, boolean qaReleaseRequired, String bpomRegNo) { }

    record StockRow(UUID factoryId, UUID warehouseId, UUID binId, BigDecimal qty) { }

    record ProducedBy(UUID woId, String woNo, UUID factoryId) { }

    /** kind is COMPLIANCE, LOT_STATUS, INSPECTION or RECALL. Only COMPLIANCE can be overridden. */
    record Hold(String kind, UUID refId, String refNo, UUID factoryId, String status, List<String> codes, boolean overridable) { }

    record LotDetail(Header header, Compliance compliance, List<StockRow> stock, List<ProducedBy> producedBy,
                     List<LotChecks.OpenFlag> openFlags, List<Hold> holds) { }

    private LotDtos() { }
}
