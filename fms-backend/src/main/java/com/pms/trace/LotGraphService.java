package com.pms.trace;

import com.pms.inventory.InventoryTraceQuery;
import com.pms.inventory.InventoryTraceQuery.LotRef;
import com.pms.inventory.InventoryTraceQuery.LotStockLocation;
import com.pms.platform.trace.LotLineage;
import com.pms.platform.trace.LotLineagePort;
import com.pms.platform.trace.LotLineagePort.Edge;
import com.pms.platform.trace.ReceiptLineagePort;
import com.pms.platform.trace.ReceiptLineagePort.ReceiptSource;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the lot genealogy graph: production lineage both ways, receipt sources, stock positions, and the blast radius. */
@Service
@Transactional(readOnly = true)
class LotGraphService implements LotLineage {

    static final int MAX_LOTS = 500;
    static final int MIN_DEPTH = 1;
    static final int MAX_DEPTH = 10;

    /**
     * A lot keeps the first role it was given: SEED, then DOWNSTREAM (forward walk), UPSTREAM (backward walk), SIBLING.
     * This is also the order kept when the graph is trimmed: the products made from a suspect lot matter most to a recall.
     */
    private static final Map<String, Integer> ROLE_PRIORITY = Map.of("SEED", 0, "DOWNSTREAM", 1, "UPSTREAM", 2, "SIBLING", 3);

    private final LotLineagePort lineage;
    private final ReceiptLineagePort receipts;
    private final InventoryTraceQuery inventory;
    private final int maxLots;

    @Autowired
    LotGraphService(LotLineagePort lineage, ReceiptLineagePort receipts, InventoryTraceQuery inventory) {
        this(lineage, receipts, inventory, MAX_LOTS);
    }

    LotGraphService(LotLineagePort lineage, ReceiptLineagePort receipts, InventoryTraceQuery inventory, int maxLots) {
        this.lineage = lineage;
        this.receipts = receipts;
        this.inventory = inventory;
        this.maxLots = maxLots;
    }

    @Override
    public Graph graph(Collection<UUID> seeds, Direction direction, int maxDepth, Set<UUID> visibleFactories) {
        int depth = Math.max(MIN_DEPTH, Math.min(MAX_DEPTH, maxDepth));
        Set<UUID> seedSet = new LinkedHashSet<>();
        if (seeds != null) seeds.stream().filter(java.util.Objects::nonNull).forEach(seedSet::add);

        Map<UUID, String> role = new LinkedHashMap<>();
        Map<UUID, Integer> depthOf = new HashMap<>();
        List<Edge> edges = new ArrayList<>();
        Set<Edge> seenEdges = new LinkedHashSet<>();
        boolean truncated = false;
        seedSet.forEach(s -> { role.put(s, "SEED"); depthOf.put(s, 0); });

        if (direction == Direction.FORWARD || direction == Direction.BLAST_RADIUS) {
            LineageWalker.Walk fwd = LineageWalker.walk(seedSet, f -> lineage.downstream(f, visibleFactories), true, depth, maxLots);
            truncated |= merge(fwd, "DOWNSTREAM", role, depthOf, edges, seenEdges);
        }
        if (direction == Direction.BACKWARD || direction == Direction.BLAST_RADIUS) {
            LineageWalker.Walk back = LineageWalker.walk(seedSet, f -> lineage.upstream(f, visibleFactories), false, depth, maxLots);
            truncated |= merge(back, "UPSTREAM", role, depthOf, edges, seenEdges);
        }
        if (direction == Direction.BLAST_RADIUS) {
            Set<UUID> roots = new LinkedHashSet<>();
            role.forEach((lot, r) -> { if (!"DOWNSTREAM".equals(r)) roots.add(lot); });
            LineageWalker.Walk fromRoots = LineageWalker.walk(roots, f -> lineage.downstream(f, visibleFactories), true, depth, maxLots);
            truncated |= merge(fromRoots, "SIBLING", role, depthOf, edges, seenEdges);
        }

        // enrich with lot data; unknown lots are dropped, and so are edges that touch them
        List<LotRef> known = inventory.findLotsByIds(role.keySet());
        Map<UUID, LotRef> lotById = new HashMap<>();
        known.forEach(l -> lotById.put(l.id(), l));
        List<UUID> kept = role.keySet().stream().filter(lotById::containsKey)
                .sorted(Comparator.<UUID>comparingInt(l -> ROLE_PRIORITY.get(role.get(l)))
                        .thenComparingInt(l -> depthOf.getOrDefault(l, 0)).thenComparing(l -> lotById.get(l).lotNo()))
                .toList();
        if (kept.size() > maxLots) {
            kept = kept.subList(0, maxLots);
            truncated = true;
        }
        Set<UUID> keptSet = new LinkedHashSet<>(kept);

        Map<UUID, List<StockSpot>> stock = stockByLot(keptSet, visibleFactories);
        Map<UUID, List<UUID>> receiptIds = receiptsByLot(kept, lotById, visibleFactories);
        // SSCC codes of the pallets holding each lot now, so a recall can be worked from pallet labels
        Map<UUID, List<InventoryTraceQuery.PalletSummary>> pallets = inventory.palletsForLots(keptSet, visibleFactories);
        List<Node> nodes = kept.stream().sorted(Comparator.<UUID>comparingInt(l -> depthOf.getOrDefault(l, 0))
                        .thenComparing(l -> lotById.get(l).lotNo()))
                .map(l -> new Node(l, lotById.get(l).itemId(), lotById.get(l).lotNo(), lotById.get(l).status(), lotById.get(l).origin(),
                        depthOf.getOrDefault(l, 0), role.get(l), stock.getOrDefault(l, List.of()), receiptIds.getOrDefault(l, List.of()),
                        pallets.getOrDefault(l, List.of()).stream().map(InventoryTraceQuery.PalletSummary::code).distinct().sorted().toList()))
                .toList();
        List<GraphEdge> graphEdges = edges.stream().filter(e -> keptSet.contains(e.inputLotId()) && keptSet.contains(e.outputLotId()))
                .map(e -> new GraphEdge(e.inputLotId(), e.outputLotId(), e.woId(), e.woNo(), e.factoryId(), e.confirmed()))
                .distinct().sorted(Comparator.comparing(GraphEdge::woNo)).toList();
        return new Graph(nodes, graphEdges, truncated);
    }

    /** Adds the walk's lots with {@code newRole} (never overriding a stronger role) and its edges. Returns the walk's truncated flag. */
    private static boolean merge(LineageWalker.Walk walk, String newRole, Map<UUID, String> role, Map<UUID, Integer> depthOf,
                                  List<Edge> edges, Set<Edge> seenEdges) {
        walk.depthByLot().forEach((lot, d) -> {
            if (!role.containsKey(lot)) {
                role.put(lot, newRole);
                depthOf.put(lot, d);
            }
        });
        walk.edges().forEach(e -> { if (seenEdges.add(e)) edges.add(e); });
        return walk.truncated();
    }

    private Map<UUID, List<StockSpot>> stockByLot(Set<UUID> lots, Set<UUID> visible) {
        Map<UUID, Map<List<UUID>, BigDecimal>> sums = new HashMap<>();
        for (LotStockLocation s : inventory.findLotStockLocations(lots, visible)) {
            if (s.qtyOnHand() == null || s.qtyOnHand().signum() <= 0) continue;
            sums.computeIfAbsent(s.lotId(), k -> new LinkedHashMap<>()).merge(List.of(s.factoryId(), s.warehouseId()), s.qtyOnHand(), BigDecimal::add);
        }
        Map<UUID, List<StockSpot>> out = new HashMap<>();
        sums.forEach((lot, m) -> out.put(lot, m.entrySet().stream()
                .map(en -> new StockSpot(en.getKey().get(0), en.getKey().get(1), en.getValue())).toList()));
        return out;
    }

    private Map<UUID, List<UUID>> receiptsByLot(List<UUID> kept, Map<UUID, LotRef> lotById, Set<UUID> visible) {
        List<UUID> receiptLots = kept.stream().filter(l -> "RECEIPT".equals(lotById.get(l).origin())).toList();
        Map<UUID, List<UUID>> out = new HashMap<>();
        if (receiptLots.isEmpty()) return out;
        for (ReceiptSource src : receipts.sourcesOf(receiptLots, visible)) {
            out.computeIfAbsent(src.lotId(), k -> new ArrayList<>()).add(src.receiptId());
        }
        return out;
    }
}
