package com.sbn.platform.trace;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Platform seam: one hop of lot lineage through production, in either direction, without depending on the work-order module.
 * Lineage is per work order: every input lot is linked to every output lot of the same work order.
 */
public interface LotLineagePort {

    /**
     * {@code confirmed} means the input lot is certainly in the output lot (the work order used only that lot of the item).
     * Otherwise the link is possible: the work order mixed several lots of the item into several outputs.
     */
    record Edge(UUID woId, String woNo, UUID factoryId, UUID inputLotId, UUID outputLotId, boolean confirmed) {
        public Edge(UUID woId, String woNo, UUID factoryId, UUID inputLotId, UUID outputLotId) {
            this(woId, woNo, factoryId, inputLotId, outputLotId, false);
        }
    }

    /** Edges whose input lot is one of {@code inputLotIds}, in work orders of the visible factories. */
    List<Edge> downstream(Collection<UUID> inputLotIds, Set<UUID> visibleFactories);

    /** Edges whose output lot is one of {@code outputLotIds}, in work orders of the visible factories. */
    List<Edge> upstream(Collection<UUID> outputLotIds, Set<UUID> visibleFactories);
}
