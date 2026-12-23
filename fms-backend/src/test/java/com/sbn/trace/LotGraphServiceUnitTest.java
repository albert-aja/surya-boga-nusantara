package com.sbn.trace;

import static org.assertj.core.api.Assertions.assertThat;

import com.sbn.inventory.InventoryTraceQuery;
import com.sbn.inventory.InventoryTraceQuery.LotRef;
import com.sbn.inventory.InventoryTraceQuery.LotStockLocation;
import com.sbn.platform.trace.LotLineage;
import com.sbn.platform.trace.LotLineage.Direction;
import com.sbn.platform.trace.LotLineage.Graph;
import com.sbn.platform.trace.LotLineage.Node;
import com.sbn.platform.trace.LotLineagePort;
import com.sbn.platform.trace.LotLineagePort.Edge;
import com.sbn.platform.trace.ReceiptLineagePort;
import com.sbn.platform.trace.ReceiptLineagePort.ReceiptSource;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class LotGraphServiceUnitTest {

    private static final UUID FACTORY = UUID.randomUUID(), ITEM = UUID.randomUUID();
    private static final UUID F = UUID.randomUUID(), B = UUID.randomUUID(), K = UUID.randomUUID(), P1 = UUID.randomUUID(),
            P2 = UUID.randomUUID(), Q = UUID.randomUUID();
    private static final UUID RECEIPT = UUID.randomUUID();

    private final List<Edge> edges = new ArrayList<>();
    private final List<Set<UUID>> factoriesSeen = new ArrayList<>();
    private final List<Set<UUID>> receiptFactoriesSeen = new ArrayList<>();
    private final Map<UUID, LotRef> lots = new java.util.HashMap<>();
    private final List<LotStockLocation> stock = new ArrayList<>();

    private final LotLineagePort port = new LotLineagePort() {
        public List<Edge> downstream(Collection<UUID> in, Set<UUID> visible) {
            factoriesSeen.add(visible);
            return edges.stream().filter(e -> in.contains(e.inputLotId())).toList();
        }
        public List<Edge> upstream(Collection<UUID> out, Set<UUID> visible) {
            factoriesSeen.add(visible);
            return edges.stream().filter(e -> out.contains(e.outputLotId())).toList();
        }
    };
    private final ReceiptLineagePort receipts = new ReceiptLineagePort() {
        public List<ReceiptSource> sourcesOf(Collection<UUID> ids, Set<UUID> visible) {
            receiptFactoriesSeen.add(visible);
            return ids.contains(F) ? List.of(new ReceiptSource(F, RECEIPT, "GRN-1", UUID.randomUUID(), Instant.now())) : List.of();
        }
        public List<UUID> lotsReceivedFrom(UUID supplier, Instant from, Instant to) { return List.of(); }
        public List<ReceiptLine> receiptLinesOf(UUID lotId, Set<UUID> visible) { return List.of(); }
    };
    private final InventoryTraceQuery inventory = (InventoryTraceQuery) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {InventoryTraceQuery.class}, (proxy, method, args) -> switch (method.getName()) {
                case "findLotsByIds" -> ((Collection<?>) args[0]).stream().map(lots::get).filter(java.util.Objects::nonNull).toList();
                case "palletsForLots" -> java.util.Map.of();
                case "findLotStockLocations" -> stock.stream().filter(s -> ((Collection<?>) args[0]).contains(s.lotId())).toList();
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private final LotGraphService service = new LotGraphService(port, receipts, inventory, 500);

    private static Edge e(String wo, UUID in, UUID out) {
        return new Edge(UUID.randomUUID(), wo, FACTORY, in, out);
    }

    private void lot(UUID id, String no, String origin) {
        lots.put(id, new LotRef(id, ITEM, no, null, origin, "AVAILABLE"));
    }

    private void fixture() {
        lot(F, "FLOUR", "RECEIPT");
        lot(B, "BULK", "PRODUCTION");
        lot(K, "PACK-FILM", "RECEIPT");
        lot(P1, "PACKED-1", "PRODUCTION");
        lot(P2, "PACKED-2", "PRODUCTION");
        lot(Q, "OTHER-FROM-FILM", "PRODUCTION");
        edges.add(e("WO-1", F, B));
        edges.add(e("WO-2", B, P1));
        edges.add(e("WO-2", B, P2));
        edges.add(e("WO-2", K, P1));
        edges.add(e("WO-2", K, P2));
        edges.add(e("WO-3", K, Q));
    }

    private static Map<UUID, Node> byLot(Graph g) {
        return g.nodes().stream().collect(Collectors.toMap(Node::lotId, n -> n));
    }

    @Test
    void forwardFromFlourReachesBulkAndPackedLots() {
        fixture();
        Graph g = service.graph(List.of(F), Direction.FORWARD, 5, Set.of(FACTORY));
        Map<UUID, Node> n = byLot(g);
        assertThat(n.keySet()).containsExactlyInAnyOrder(F, B, P1, P2);
        assertThat(n.get(F).role()).isEqualTo("SEED");
        assertThat(n.get(B).role()).isEqualTo("DOWNSTREAM");
        assertThat(n.get(B).depth()).isEqualTo(1);
        assertThat(n.get(P1).depth()).isEqualTo(2);
        assertThat(g.edges()).extracting(LotLineage.GraphEdge::woNo).contains("WO-1", "WO-2");
    }

    @Test
    void backwardFromAPackedLotReachesBulkFlourAndPackagingWithTheReceiptSource() {
        fixture();
        Graph g = service.graph(List.of(P1), Direction.BACKWARD, 5, Set.of(FACTORY));
        Map<UUID, Node> n = byLot(g);
        assertThat(n.keySet()).containsExactlyInAnyOrder(P1, B, K, F);
        assertThat(n.get(B).role()).isEqualTo("UPSTREAM");
        assertThat(n.get(F).depth()).isEqualTo(2);
        assertThat(n.get(F).receiptIds()).containsExactly(RECEIPT);
        assertThat(n.get(K).receiptIds()).isEmpty();
        // edges point in production direction even for a backward walk
        assertThat(g.edges()).allSatisfy(x -> assertThat(x.toLotId()).isNotEqualTo(F));
    }

    @Test
    void blastRadiusFindsSiblingsMadeFromTheSameSuspectInputs() {
        fixture();
        Graph g = service.graph(List.of(P1), Direction.BLAST_RADIUS, 5, Set.of(FACTORY));
        Map<UUID, Node> n = byLot(g);
        assertThat(n.keySet()).containsExactlyInAnyOrder(P1, B, K, F, P2, Q);
        assertThat(n.get(P1).role()).isEqualTo("SEED");
        assertThat(n.get(B).role()).isEqualTo("UPSTREAM");
        assertThat(n.get(P2).role()).isEqualTo("SIBLING");
        assertThat(n.get(Q).role()).isEqualTo("SIBLING");
    }

    @Test
    void downstreamOfASeedIsDownstreamNotSiblingInABlastRadius() {
        fixture();
        Graph g = service.graph(List.of(B), Direction.BLAST_RADIUS, 5, Set.of(FACTORY));
        Map<UUID, Node> n = byLot(g);
        assertThat(n.get(P1).role()).isEqualTo("DOWNSTREAM");
        assertThat(n.get(P2).role()).isEqualTo("DOWNSTREAM");
        assertThat(n.get(F).role()).isEqualTo("UPSTREAM");
        assertThat(n).doesNotContainKey(Q); // K is not upstream of B, so lots made only from K are outside the radius
    }

    @Test
    void unknownSeedGivesAGraphWithoutNodes() {
        fixture();
        Graph g = service.graph(List.of(UUID.randomUUID()), Direction.FORWARD, 5, Set.of(FACTORY));
        assertThat(g.nodes()).isEmpty();
        assertThat(g.edges()).isEmpty();
    }

    @Test
    void visibleFactoriesAreHandedToThePortOnEveryHop() {
        fixture();
        service.graph(List.of(F), Direction.FORWARD, 5, Set.of(FACTORY));
        assertThat(factoriesSeen).isNotEmpty().allSatisfy(s -> assertThat(s).isEqualTo(Set.of(FACTORY)));
    }

    @Test
    void depthIsClamped() {
        UUID[] chain = new UUID[15];
        for (int i = 0; i < chain.length; i++) {
            chain[i] = UUID.randomUUID();
            lot(chain[i], "L" + i, "PRODUCTION");
            if (i > 0) edges.add(e("WO-" + i, chain[i - 1], chain[i]));
        }
        assertThat(service.graph(List.of(chain[0]), Direction.FORWARD, 99, Set.of(FACTORY)).nodes()).hasSize(11);
        assertThat(service.graph(List.of(chain[0]), Direction.FORWARD, 0, Set.of(FACTORY)).nodes()).hasSize(2);
    }

    @Test
    void truncationIsReported() {
        UUID root = UUID.randomUUID();
        lot(root, "ROOT", "PRODUCTION");
        for (int i = 0; i < 10; i++) {
            UUID c = UUID.randomUUID();
            lot(c, "C" + i, "PRODUCTION");
            edges.add(e("WO-X", root, c));
        }
        Graph g = new LotGraphService(port, receipts, inventory, 3).graph(List.of(root), Direction.FORWARD, 5, Set.of(FACTORY));
        assertThat(g.nodes()).hasSize(3);
        assertThat(g.truncated()).isTrue();
        assertThat(g.edges()).allSatisfy(x -> assertThat(new HashSet<>(g.nodes().stream().map(Node::lotId).toList()))
                .contains(x.fromLotId(), x.toLotId()));
    }

    @Test
    void stockSpotsWithZeroQuantityAreDropped() {
        fixture();
        UUID wh = UUID.randomUUID();
        stock.add(new LotStockLocation(FACTORY, wh, null, ITEM, B, "BULK", "FG", new BigDecimal("5")));
        stock.add(new LotStockLocation(FACTORY, wh, null, ITEM, F, "FLOUR", "RAW", BigDecimal.ZERO));
        Graph g = service.graph(List.of(F), Direction.FORWARD, 5, Set.of(FACTORY));
        assertThat(byLot(g).get(B).stock()).hasSize(1);
        assertThat(byLot(g).get(F).stock()).isEmpty();
    }

    @Test
    void twoSeedsWork() {
        fixture();
        Graph g = service.graph(List.of(P1, P2), Direction.BACKWARD, 5, Set.of(FACTORY));
        assertThat(byLot(g).keySet()).containsExactlyInAnyOrder(P1, P2, B, K, F);
        assertThat(byLot(g).get(P1).role()).isEqualTo("SEED");
        assertThat(byLot(g).get(P2).role()).isEqualTo("SEED");
    }

    @Test
    void truncationKeepsDownstreamLotsAheadOfUpstreamOnes() {
        fixture();
        // seed B has upstream F and downstream P1, P2; with room for only 3 lots the products must survive, not the flour
        Graph g = new LotGraphService(port, receipts, inventory, 3).graph(List.of(B), Direction.BLAST_RADIUS, 5, Set.of(FACTORY));
        assertThat(g.truncated()).isTrue();
        assertThat(byLot(g).keySet()).contains(B, P1, P2).doesNotContain(F);
    }

    @Test
    void receiptSourcesAreLookedUpOnlyForTheVisibleFactories() {
        fixture();
        service.graph(List.of(F), Direction.FORWARD, 5, Set.of(FACTORY));
        assertThat(receiptFactoriesSeen).isNotEmpty().allSatisfy(s -> assertThat(s).isEqualTo(Set.of(FACTORY)));
    }
}
