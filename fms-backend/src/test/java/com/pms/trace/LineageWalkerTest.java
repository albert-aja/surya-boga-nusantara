package com.pms.trace;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.platform.trace.LotLineagePort.Edge;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class LineageWalkerTest {

    private static final UUID FACTORY = UUID.randomUUID();
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID(), D = UUID.randomUUID();

    private static Edge e(UUID in, UUID out) {
        return new Edge(UUID.randomUUID(), "WO-" + in.toString().substring(0, 4) + out.toString().substring(0, 4), FACTORY, in, out);
    }

    /** Graph as a list of edges; the hop function answers for either direction like the real port would. */
    private static Function<Set<UUID>, List<Edge>> hop(boolean forward, List<Edge> all) {
        return frontier -> all.stream().filter(x -> frontier.contains(forward ? x.inputLotId() : x.outputLotId())).toList();
    }

    @Test
    void forwardChainGivesDepthsAndEdges() {
        List<Edge> g = List.of(e(A, B), e(B, C));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), hop(true, g), true, 5, 500);
        assertThat(w.depthByLot()).containsEntry(A, 0).containsEntry(B, 1).containsEntry(C, 2).hasSize(3);
        assertThat(w.edges()).hasSize(2);
        assertThat(w.truncated()).isFalse();
    }

    @Test
    void backwardMirrorsForward() {
        List<Edge> g = List.of(e(A, B), e(B, C));
        LineageWalker.Walk w = LineageWalker.walk(List.of(C), hop(false, g), false, 5, 500);
        assertThat(w.depthByLot()).containsEntry(C, 0).containsEntry(B, 1).containsEntry(A, 2);
        assertThat(w.edges()).hasSize(2);
    }

    @Test
    void diamondListsTheJoinOnceWithAllFourEdges() {
        List<Edge> g = List.of(e(A, B), e(A, C), e(B, D), e(C, D));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), hop(true, g), true, 5, 500);
        assertThat(w.depthByLot()).hasSize(4).containsEntry(D, 2);
        assertThat(w.edges()).hasSize(4);
    }

    @Test
    void cycleTerminatesWithBothEdges() {
        List<Edge> g = List.of(e(A, B), e(B, A));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), hop(true, g), true, 10, 500);
        assertThat(w.depthByLot()).hasSize(2);
        assertThat(w.edges()).hasSize(2);
    }

    @Test
    void selfLoopsAreIgnored() {
        List<Edge> g = List.of(e(A, A), e(A, B));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), hop(true, g), true, 5, 500);
        assertThat(w.depthByLot()).hasSize(2);
        assertThat(w.edges()).hasSize(1);
    }

    @Test
    void maxDepthStopsTheWalkWithoutTruncation() {
        List<Edge> g = List.of(e(A, B), e(B, C));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), hop(true, g), true, 1, 500);
        assertThat(w.depthByLot()).hasSize(2).doesNotContainKey(C);
        assertThat(w.truncated()).isFalse();
    }

    @Test
    void maxLotsTruncatesAFanOutAndDropsEdgesToUnaddedLots() {
        List<Edge> g = new ArrayList<>();
        for (int i = 0; i < 10; i++) g.add(e(A, UUID.randomUUID()));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), hop(true, g), true, 5, 3);
        assertThat(w.depthByLot()).hasSize(3);
        assertThat(w.truncated()).isTrue();
        assertThat(w.edges()).hasSize(2);
    }

    @Test
    void twoSeedsMergeTheirFrontiers() {
        List<Edge> g = List.of(e(A, C), e(B, C));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A, B), hop(true, g), true, 5, 500);
        assertThat(w.depthByLot()).hasSize(3).containsEntry(C, 1);
        assertThat(w.edges()).hasSize(2);
    }

    @Test
    void emptyOrNullSeedsGiveAnEmptyWalk() {
        assertThat(LineageWalker.walk(List.of(), hop(true, List.of()), true, 5, 500).depthByLot()).isEmpty();
        assertThat(LineageWalker.walk(null, hop(true, List.of()), true, 5, 500).depthByLot()).isEmpty();
    }

    @Test
    void edgesThatDoNotTouchTheFrontierAreIgnored() {
        Function<Set<UUID>, List<Edge>> noisy = frontier -> List.of(e(C, D));
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), noisy, true, 5, 500);
        assertThat(w.depthByLot()).hasSize(1);
        assertThat(w.edges()).isEmpty();
    }

    @Test
    void duplicateEdgesAreReturnedOnce() {
        Edge dup = e(A, B);
        LineageWalker.Walk w = LineageWalker.walk(List.of(A), f -> List.of(dup, dup), true, 5, 500);
        assertThat(w.edges()).hasSize(1);
    }

    @Test
    void seedsBeyondTheCapAreTruncated() {
        List<UUID> seeds = new ArrayList<>();
        for (int i = 0; i < 5; i++) seeds.add(UUID.randomUUID());
        LineageWalker.Walk w = LineageWalker.walk(seeds, hop(true, List.of()), true, 5, 3);
        assertThat(w.depthByLot()).hasSize(3);
        assertThat(w.truncated()).isTrue();
    }

    @SuppressWarnings("unused")
    private static Collection<UUID> unused() {
        return List.of();
    }
}
