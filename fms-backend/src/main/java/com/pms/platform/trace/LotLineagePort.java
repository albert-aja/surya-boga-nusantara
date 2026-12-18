package com.pms.platform.trace;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Platform seam: one hop of lot lineage through production, in either direction, without depending on the work-order module.
 * Lineage is per work order: every input lot is linked to every output lot of the same work order.
 */
public interface LotLineagePort {

    record Edge(UUID woId, String woNo, UUID factoryId, UUID inputLotId, UUID outputLotId) { }

    /** Edges whose input lot is one of {@code inputLotIds}, in work orders of the visible factories. */
    List<Edge> downstream(Collection<UUID> inputLotIds, Set<UUID> visibleFactories);

    /** Edges whose output lot is one of {@code outputLotIds}, in work orders of the visible factories. */
    List<Edge> upstream(Collection<UUID> outputLotIds, Set<UUID> visibleFactories);
}
