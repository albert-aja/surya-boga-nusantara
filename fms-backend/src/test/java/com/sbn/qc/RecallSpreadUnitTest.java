package com.sbn.qc;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.platform.trace.LotLineage.Graph;
import com.sbn.platform.trace.LotLineage.GraphEdge;
import com.sbn.platform.trace.LotLineage.Node;
import com.sbn.platform.trace.LotLineage.StockSpot;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecallSpreadUnitTest {

    private static final UUID FA = UUID.randomUUID(), FB = UUID.randomUUID(), WH1 = UUID.randomUUID(), WH2 = UUID.randomUUID(), WH3 = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID(), SEED = UUID.randomUUID(), UP = UUID.randomUUID(), SIB = UUID.randomUUID(),
            DOWN = UUID.randomUUID(), WO1 = UUID.randomUUID(), WO2 = UUID.randomUUID();

    private static Node node(UUID lot, String no, String role, List<StockSpot> stock) {
        return new Node(lot, ITEM, no, "AVAILABLE", "PRODUCTION", 1, role, stock, List.of());
    }

    private static StockSpot spot(UUID f, UUID w, String qty) {
        return new StockSpot(f, w, new BigDecimal(qty));
    }

    private Graph graph(boolean truncated) {
        return new Graph(List.of(
                node(SEED, "SEED-LOT", "SEED", List.of(spot(FA, WH1, "9"))),
                node(UP, "UP-LOT", "UPSTREAM", List.of(spot(FA, WH1, "5"))),
                node(SIB, "SIB-LOT", "SIBLING", List.of(spot(FA, WH2, "3"), spot(FB, WH3, "4"))),
                node(DOWN, "DOWN-LOT", "DOWNSTREAM", List.of())),
                List.of(new GraphEdge(UP, SEED, WO1, "WO-1", FA), new GraphEdge(UP, SIB, WO2, "WO-2", FA), new GraphEdge(SEED, DOWN, WO2, "WO-3", FA)),
                truncated);
    }

    @Test
    void upstreamAndSiblingLotsGetOneWarehouseFindingPerStockSpotWithARoleNote() {
        BlastRadiusPlanner.Plan plan = BlastRadiusPlanner.plan(graph(false), Set.of());
        List<BlastRadiusPlanner.PlannedFinding> wh = plan.findings().stream().filter(f -> f.locationType().equals("WAREHOUSE")).toList();
        assertThat(wh).hasSize(3);
        assertThat(wh).extracting(BlastRadiusPlanner.PlannedFinding::lotId).containsExactlyInAnyOrder(UP, SIB, SIB);
        assertThat(wh).filteredOn(f -> f.lotId().equals(UP)).first().extracting(BlastRadiusPlanner.PlannedFinding::note).isEqualTo("blast radius: UPSTREAM");
        assertThat(wh).filteredOn(f -> f.lotId().equals(SIB)).extracting(BlastRadiusPlanner.PlannedFinding::factoryId).containsExactlyInAnyOrder(FA, FB);
    }

    @Test
    void theSeedLotItselfIsNeverPlanned() {
        BlastRadiusPlanner.Plan plan = BlastRadiusPlanner.plan(graph(false), Set.of());
        assertThat(plan.findings()).noneMatch(f -> SEED.equals(f.lotId()));
    }

    @Test
    void everyEdgeWhoseOutputIsNotASeedGivesAWorkOrderFindingWithZeroQty() {
        BlastRadiusPlanner.Plan plan = BlastRadiusPlanner.plan(graph(false), Set.of());
        List<BlastRadiusPlanner.PlannedFinding> wo = plan.findings().stream().filter(f -> f.locationType().equals("WO")).toList();
        assertThat(wo).extracting(BlastRadiusPlanner.PlannedFinding::lotId).containsExactlyInAnyOrder(SIB, DOWN);
        assertThat(wo).allSatisfy(f -> assertThat(f.qty()).isEqualByComparingTo("0"));
        assertThat(wo).filteredOn(f -> f.lotId().equals(DOWN)).first().extracting(BlastRadiusPlanner.PlannedFinding::locationRef).isEqualTo("WO-3");
    }

    @Test
    void aLotWithoutStockProducesNoWarehouseFinding() {
        BlastRadiusPlanner.Plan plan = BlastRadiusPlanner.plan(graph(false), Set.of());
        assertThat(plan.findings()).noneMatch(f -> f.locationType().equals("WAREHOUSE") && DOWN.equals(f.lotId()));
    }

    @Test
    void existingFindingsAreNotPlannedAgain() {
        Set<String> existing = Set.of(BlastRadiusPlanner.key("WAREHOUSE", WH1, ITEM, UP), BlastRadiusPlanner.key("WO", WO2, ITEM, SIB));
        BlastRadiusPlanner.Plan plan = BlastRadiusPlanner.plan(graph(false), existing);
        assertThat(plan.findings()).noneMatch(f -> f.lotId().equals(UP));
        assertThat(plan.findings()).noneMatch(f -> f.locationType().equals("WO") && f.lotId().equals(SIB));
        assertThat(plan.findings()).anyMatch(f -> f.locationType().equals("WAREHOUSE") && f.lotId().equals(SIB));
    }

    @Test
    void truncationIsPassedThrough() {
        assertThat(BlastRadiusPlanner.plan(graph(true), Set.of()).truncated()).isTrue();
        assertThat(BlastRadiusPlanner.plan(graph(false), Set.of()).truncated()).isFalse();
    }

    @Test
    void emptyGraphPlansNothing() {
        assertThat(BlastRadiusPlanner.plan(new Graph(List.of(), List.of(), false), Set.of()).findings()).isEmpty();
    }

    @Test
    void aTruncatedPlanIsRefusedUnlessTheCallerAcceptsIt() {
        BlastRadiusPlanner.Plan truncated = BlastRadiusPlanner.plan(graph(true), Set.of());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> BlastRadiusPlanner.requireComplete(truncated, false))
                .isInstanceOf(com.sbn.platform.web.ConflictException.class).extracting("code").isEqualTo("GRAPH_TRUNCATED");
        org.assertj.core.api.Assertions.assertThatCode(() -> BlastRadiusPlanner.requireComplete(truncated, true)).doesNotThrowAnyException();
        org.assertj.core.api.Assertions.assertThatCode(() -> BlastRadiusPlanner.requireComplete(BlastRadiusPlanner.plan(graph(false), Set.of()), false))
                .doesNotThrowAnyException();
    }
}
