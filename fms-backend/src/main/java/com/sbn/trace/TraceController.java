package com.sbn.trace;

import com.sbn.inventory.InventoryTraceQuery;
import com.sbn.inventory.InventoryTraceQuery.LotRef;
import com.sbn.platform.scope.ScopeGuard;
import com.sbn.platform.trace.LotLineage;
import com.sbn.platform.trace.LotLineage.Direction;
import com.sbn.platform.web.BusinessRuleException;
import com.sbn.platform.web.NotFoundException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trace/lots")
class TraceController {

    static final int DEFAULT_DEPTH = 5;
    private static final String VIEW = "TRACE_VIEW";

    private final LotLineage lineage;
    private final InventoryTraceQuery inventory;
    private final ScopeGuard scope;

    TraceController(LotLineage lineage, InventoryTraceQuery inventory, ScopeGuard scope) {
        this.lineage = lineage;
        this.inventory = inventory;
        this.scope = scope;
    }

    @GetMapping("/{lotId}/graph")
    @PreAuthorize("hasAuthority('TRACE_VIEW')")
    LotLineage.Graph byId(@PathVariable UUID lotId, @RequestParam(required = false) String direction,
                          @RequestParam(required = false) Integer maxDepth) {
        LotRef lot = inventory.findLotById(lotId).orElseThrow(() -> new NotFoundException("Lot not found"));
        return graph(List.of(lot.id()), direction, maxDepth);
    }

    @GetMapping("/graph")
    @PreAuthorize("hasAuthority('TRACE_VIEW')")
    LotLineage.Graph byLotNo(@RequestParam String lotNo, @RequestParam(required = false) String direction,
                             @RequestParam(required = false) Integer maxDepth) {
        List<UUID> seeds = inventory.findLotsByNo(lotNo).stream().map(LotRef::id).toList();
        if (seeds.isEmpty()) throw new NotFoundException("Lot not found");
        return graph(seeds, direction, maxDepth);
    }

    private LotLineage.Graph graph(List<UUID> seeds, String direction, Integer maxDepth) {
        Direction dir = parseDirection(direction);
        int depth = clampDepth(maxDepth);
        Set<UUID> visible = scope.current().factoryIds(VIEW);
        return lineage.graph(seeds, dir, depth, visible);
    }

    static Direction parseDirection(String raw) {
        if (raw == null || raw.isBlank()) return Direction.FORWARD;
        try {
            return Direction.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("DIRECTION_INVALID", "direction must be FORWARD, BACKWARD or BLAST_RADIUS");
        }
    }

    static int clampDepth(Integer raw) {
        if (raw == null) return DEFAULT_DEPTH;
        return Math.max(LotGraphService.MIN_DEPTH, Math.min(LotGraphService.MAX_DEPTH, raw));
    }
}
