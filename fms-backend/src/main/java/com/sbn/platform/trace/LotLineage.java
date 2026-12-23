package com.sbn.platform.trace;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Platform seam: the lot genealogy graph (production and receipt lineage), for modules such as recalls. */
public interface LotLineage {

    enum Direction { FORWARD, BACKWARD, BLAST_RADIUS }

    /** One qualifying stock position of a lot: factory, warehouse and quantity on hand (> 0). */
    record StockSpot(UUID factoryId, UUID warehouseId, BigDecimal qtyOnHand) { }

    /**
     * {@code role} is SEED, UPSTREAM, DOWNSTREAM or SIBLING (a lot made from a seed's suspect inputs but not from the seed itself).
     * {@code depth} counts hops from the nearest seed (a sibling: hops from the seed or upstream lot it was reached from).
     */
    record Node(UUID lotId, UUID itemId, String lotNo, String status, String origin, int depth, String role,
                List<StockSpot> stock, List<UUID> receiptIds, List<String> pallets) {
        public Node(UUID lotId, UUID itemId, String lotNo, String status, String origin, int depth, String role,
                    List<StockSpot> stock, List<UUID> receiptIds) {
            this(lotId, itemId, lotNo, status, origin, depth, role, stock, receiptIds, List.of());
        }
    }

    /** An edge always points in production direction: input lot to output lot of work order {@code woId}. */
    record GraphEdge(UUID fromLotId, UUID toLotId, UUID woId, String woNo, UUID factoryId, boolean confirmed) {
        public GraphEdge(UUID fromLotId, UUID toLotId, UUID woId, String woNo, UUID factoryId) {
            this(fromLotId, toLotId, woId, woNo, factoryId, false);
        }
    }

    record Graph(List<Node> nodes, List<GraphEdge> edges, boolean truncated) { }

    Graph graph(Collection<UUID> seeds, Direction direction, int maxDepth, Set<UUID> visibleFactories);
}
