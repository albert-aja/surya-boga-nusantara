package com.sbn.platform.qc;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Platform seam: quality facts about a lot (inspections, open recall findings), for read models such as the lot page. */
public interface LotQcLookup {

    record InspectionView(UUID id, String no, UUID factoryId, String inspectionType, String status) { }

    record RecallFindingView(UUID recallId, String recallNo, UUID factoryId, String status) { }

    /** Inspections of the lot in all statuses, newest first, only for the visible factories. */
    List<InspectionView> inspectionsFor(UUID lotId, Set<UUID> visibleFactories);

    /** Recall findings of the lot still FOUND or QUARANTINED, only for the visible factories. */
    List<RecallFindingView> openRecallFindingsFor(UUID lotId, Set<UUID> visibleFactories);
}
