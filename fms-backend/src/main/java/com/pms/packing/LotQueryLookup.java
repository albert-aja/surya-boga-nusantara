package com.pms.packing;

import com.pms.inventory.LotQuery;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Adapter over the inventory module's public lot lookup. */
@Component
class LotQueryLookup implements LotLookup {

    private final LotQuery lots;

    LotQueryLookup(LotQuery lots) {
        this.lots = lots;
    }

    @Override
    public Optional<LotRef> find(UUID lotId) {
        return lots.find(lotId).map(l -> new LotRef(l.id(), l.itemId(), l.status(), lots.factoriesHolding(lotId)));
    }
}
