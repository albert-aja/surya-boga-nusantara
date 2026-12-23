package com.sbn.trace;

import com.sbn.platform.trace.LotLineagePort.Edge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Breadth-first lot walk: cycle-safe, depth-capped and size-capped. Pure: the next hop is supplied by the caller. */
final class LineageWalker {

    record Walk(Map<UUID, Integer> depthByLot, List<Edge> edges, boolean truncated) { }

    private LineageWalker() { }

    /**
     * Walks from {@code seeds}. Forward: edge inputs are the frontier and edge outputs are new lots; backward is the mirror.
     * Each lot is expanded once. At most {@code maxDepth} hops; when a new lot would exceed {@code maxLots} the walk stops
     * adding lots, {@code truncated} is true, and edges to lots that were not added are left out.
     */
    static Walk walk(Collection<UUID> seeds, Function<Set<UUID>, List<Edge>> nextHop, boolean forward, int maxDepth, int maxLots) {
        Map<UUID, Integer> depth = new LinkedHashMap<>();
        List<Edge> edges = new ArrayList<>();
        Set<Edge> seenEdges = new LinkedHashSet<>();
        boolean truncated = false;
        Set<UUID> frontier = new LinkedHashSet<>();
        if (seeds != null) {
            for (UUID s : seeds) {
                if (s == null || depth.containsKey(s)) continue;
                if (depth.size() >= maxLots) {
                    truncated = true;
                    continue;
                }
                depth.put(s, 0);
                frontier.add(s);
            }
        }
        for (int hop = 1; hop <= maxDepth && !frontier.isEmpty(); hop++) {
            Set<UUID> next = new LinkedHashSet<>();
            for (Edge e : nextHop.apply(frontier)) {
                UUID from = forward ? e.inputLotId() : e.outputLotId();
                UUID to = forward ? e.outputLotId() : e.inputLotId();
                if (from == null || to == null || from.equals(to) || !frontier.contains(from)) continue;
                if (!depth.containsKey(to)) {
                    if (depth.size() >= maxLots) {
                        truncated = true;
                        continue;
                    }
                    depth.put(to, hop);
                    next.add(to);
                }
                if (seenEdges.add(e)) edges.add(e);
            }
            frontier = next;
        }
        return new Walk(depth, edges, truncated);
    }
}
