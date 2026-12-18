package com.pms.qc;

import com.pms.platform.trace.LotLineage.Graph;
import com.pms.platform.trace.LotLineage.GraphEdge;
import com.pms.platform.trace.LotLineage.Node;
import com.pms.platform.trace.LotLineage.StockSpot;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Turns a blast-radius lot graph into the recall findings still to be added. Pure: the caller does the inserts. */
final class BlastRadiusPlanner {

    private static final UUID NIL = new UUID(0L, 0L);

    record PlannedFinding(UUID factoryId, String locationType, UUID locationId, String locationRef, UUID itemId,
                          UUID lotId, String lotNo, BigDecimal qty, String note) { }

    record Plan(List<PlannedFinding> findings, boolean truncated) { }

    private BlastRadiusPlanner() { }

    /** Same shape as the unique index on qc.recall_finding. */
    static String key(String locationType, UUID locationId, UUID itemId, UUID lotId) {
        return locationType + "|" + locationId + "|" + itemId + "|" + (lotId == null ? NIL : lotId);
    }

    /**
     * Warehouse findings for the stock of every non-seed lot, and a work-order finding for every edge whose output is not a seed.
     * Seed lots are left to the normal trace; keys already present are skipped so earlier quantities are never overwritten.
     */
    static Plan plan(Graph graph, Set<String> existingKeys) {
        Map<UUID, Node> nodes = new HashMap<>();
        graph.nodes().forEach(n -> nodes.put(n.lotId(), n));
        Map<String, PlannedFinding> out = new LinkedHashMap<>();
        for (Node n : graph.nodes()) {
            if ("SEED".equals(n.role())) continue;
            for (StockSpot s : n.stock()) {
                add(out, existingKeys, new PlannedFinding(s.factoryId(), "WAREHOUSE", s.warehouseId(), "WAREHOUSE", n.itemId(),
                        n.lotId(), n.lotNo(), s.qtyOnHand(), "blast radius: " + n.role()));
            }
        }
        for (GraphEdge e : graph.edges()) {
            Node output = nodes.get(e.toLotId());
            if (output == null || "SEED".equals(output.role())) continue;
            add(out, existingKeys, new PlannedFinding(e.factoryId(), "WO", e.woId(), e.woNo(), output.itemId(),
                    output.lotId(), output.lotNo(), BigDecimal.ZERO, "blast radius: " + output.role()));
        }
        return new Plan(List.copyOf(out.values()), graph.truncated());
    }

    /** A truncated graph is a partial picture of the radius: refuse to record it unless the caller accepts that. */
    static void requireComplete(Plan plan, boolean acceptTruncated) {
        if (plan.truncated() && !acceptTruncated) {
            throw new com.pms.platform.web.ConflictException("GRAPH_TRUNCATED",
                    "The blast radius is larger than the graph limit, so the result is partial; narrow the recall or send acceptTruncated=true");
        }
    }

    private static void add(Map<String, PlannedFinding> out, Set<String> existing, PlannedFinding f) {
        String k = key(f.locationType(), f.locationId(), f.itemId(), f.lotId());
        if (!existing.contains(k)) out.putIfAbsent(k, f);
    }
}
