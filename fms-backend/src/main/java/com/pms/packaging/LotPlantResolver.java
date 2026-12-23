package com.pms.packaging;

import com.pms.inventory.InventoryTraceQuery;
import com.pms.platform.trace.LotLineagePort;
import com.pms.platform.trace.ReceiptLineagePort;
import com.pms.platform.web.BusinessRuleException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Decides which factory is "the plant" for a lot: where it was produced, else where it was received, else the one factory
 * that holds it. An unclear answer is refused, never guessed: a pack with the wrong plant address is a labelling error.
 */
@Component
class LotPlantResolver {

    private final LotLineagePort lineage;
    private final ReceiptLineagePort receipts;
    private final InventoryTraceQuery inventory;

    LotPlantResolver(LotLineagePort lineage, ReceiptLineagePort receipts, InventoryTraceQuery inventory) {
        this.lineage = lineage;
        this.receipts = receipts;
        this.inventory = inventory;
    }

    /**
     * The plant factory of the lot, worked out from ALL factories (never from what the caller may see: a hidden factory's
     * evidence must still count, or a scoped user would get the next-weakest answer, which is a guess).
     * A lot made by production whose work order left no trace is refused rather than placed by where its stock sits now.
     */
    UUID resolve(UUID lotId, boolean madeByProduction, Set<UUID> allFactories) {
        UUID plant = pick(lineage.upstream(List.of(lotId), allFactories).stream().map(LotLineagePort.Edge::factoryId).toList());
        if (plant == null && madeByProduction) {
            throw new BusinessRuleException("LOT_PLANT_UNKNOWN", "The plant of this lot cannot be worked out: it was produced but its work order left no trace");
        }
        if (plant == null) plant = pick(receipts.receiptLinesOf(lotId, allFactories).stream().map(ReceiptLineagePort.ReceiptLine::factoryId).toList());
        if (plant == null) plant = pick(inventory.findLotStockLocations(List.of(lotId), allFactories).stream().map(InventoryTraceQuery.LotStockLocation::factoryId).toList());
        if (plant == null) throw new BusinessRuleException("LOT_PLANT_UNKNOWN", "The plant of this lot cannot be worked out: it has no production, receipt or stock in a factory");
        return plant;
    }

    /** The single factory in the list; null when there is none; refused when there are several. */
    private static UUID pick(List<UUID> factories) {
        Set<UUID> distinct = new LinkedHashSet<>(factories);
        if (distinct.isEmpty()) return null;
        if (distinct.size() > 1) throw new BusinessRuleException("LOT_PLANT_UNKNOWN", "The plant of this lot is not clear: it relates to more than one factory");
        return distinct.iterator().next();
    }
}
