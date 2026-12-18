# Food Pivot Trace Graph and Recall Implementation Plan (forward/backward lot graph, blast radius, recall holds)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** One lot genealogy graph that walks both ways (raw and packaging lots → bulk batch → finished lot → pallet/stock, and back to the supplier receipt), a "blast radius" that finds every lot touched by a suspect lot, recall quarantine that spreads over that radius, and a release blocker so a lot under an active recall cannot return to AVAILABLE by any route.

**Architecture:** Two new platform seams (`LotLineagePort` implemented in `wo`, `ReceiptLineagePort` implemented in `procurement`) keep every module out of the others' tables. A new `trace` module holds a pure, cycle-safe, capped `LineageWalker` and a `LotGraphService` that implements a public seam `platform.trace.LotLineage`. `qc` (recalls) uses that seam and gains a `LotReleaseBlocker`. The existing `GET /api/v1/work-orders/trace` and the existing recall forward trace are left as they are.

**Tech Stack:** Java 21, Spring Boot, Postgres 16 + Flyway, JUnit 5. `*IT` need Docker; if Docker is off they are compile-only and must be reported as not run.

**Spec:** `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md` (Lot Traceability, Trace row of the module map). **Source rules:** `docs/domain/food-factory-formulas-and-process-rules.md` (section 6, lot traceability). **Earlier plans:** foundation, intake, baking, packing, cold chain (merged to `main`).

**Plan series:** plan 6 of N. Later: Halal line segregation and CPPOB/SJPH dossiers (they will read this graph); remaining process rules; packaging crafting; loss cost; web and mobile screens.

## Global Constraints

- Migration append-only: next file is `V44__trace_permissions.sql`.
- Only `com.pms.wo` mentions `wo.*` tables, only `com.pms.procurement` mentions `proc.*`, only `com.pms.inventory` mentions `inv.*`, only `com.pms.qc` mentions `qc.*` (ownership tests scan all of `src/main/java/com/pms`). The new `com.pms.trace` module uses no table names at all and may depend only on `com.pms.platform..`, `com.pms.inventory` public queries (`InventoryTraceQuery`) and `ItemQuery`; not on wo, procurement, qc, org, iam. `nobodyDependsOnTrace` except through `com.pms.platform.trace` interfaces.
- Lineage granularity is **per work order**: every input lot (kind `ISSUE` or `CONSUME`) of a work order is linked to every output lot (kind `OUTPUT`) of that work order. This is deliberately over-inclusive for recalls (the data has no per-lot attribution). Quantities are not propagated.
- Walks are capped: default `maxDepth` 5 hops, hard maximum 10; at most 500 lots per graph; `truncated` is reported, never silent.
- Visibility: a graph shows only edges of work orders in factories the caller may see (`scope.current().factoryIds("TRACE_VIEW")`); lots themselves are global.
- New permission `TRACE_VIEW` (V44) for `SUPER_ADMIN`, `FACTORY_MANAGER`, `VIEWER`. Recall actions keep `QC_RECALL_MANAGE`.
- Lots under an active recall: `qc.recall.status <> 'CLOSED'` and a `qc.recall_finding` for the lot with status `FOUND` or `QUARANTINED`.

## Review Focus

- Cycles (lot A makes B makes A through returns or rework) and a work order whose output lot is also one of its input lots (expect: terminates, each lot once).
- A lot seeded that does not exist, or has no work-order history (expect: a graph with only the seed; for a RECEIPT lot upstream shows the receipt source).
- A work order with inputs but no outputs yet, or outputs but no inputs (expect: no edges, no crash).
- The cap: a wide fan-out (expect: stops at 500 lots with `truncated = true`, depth cap honoured).
- Factory visibility: a work order in a factory the caller cannot see (expect: its edges are not returned and not counted).
- Blast radius = backward to roots, then forward from every root and the seed (expect: sibling lots made from the same suspect input appear, marked as siblings).
- Recall hold: lot with an OPEN recall finding cannot be released by QA release, QC pass, NCR use-as-is, `extendExpiry` (all go through `LotStatusService`); after the recall is CLOSED or the finding is RETURNED/REPLACED/DISPOSED the hold lifts.
- Existing `RecallService` behaviour for recalls that do not use the new endpoint must not change.

---

## File Structure

- Create (platform seams): `platform/trace/LotLineagePort.java`, `platform/trace/ReceiptLineagePort.java`, `platform/trace/LotLineage.java`.
- Create (adapters): `wo/WorkOrderLineageAdapter.java`, `procurement/ReceiptLineageAdapter.java`.
- Modify: `inventory/InventoryTraceQuery.java`, `inventory/InventoryTraceQueryService.java`, `qc/RecallService.java`, `qc/RecallController.java`, `qc/QcPhase4bDtos.java` (only what Task 6 needs), `src/test/java/com/pms/architecture/StandaloneArchitectureTest.java`, `docs/domain/seed-profiles.md`.
- Create (trace): `trace/LineageWalker.java`, `trace/LotGraphService.java`, `trace/TraceController.java`, `trace/TraceDtos.java`.
- Create (qc): `qc/RecallHoldBlocker.java`, `qc/RecallHoldStore.java`, `qc/JdbcRecallHoldStore.java`.
- Migration: `V44__trace_permissions.sql`. Java under `fms-backend/src/main/java/com/pms/`; tests mirror packages under `src/test/java/com/pms/`.

---

### Task 1: Batch lot lookup (inventory)

**Files:**
- Modify: `inventory/InventoryTraceQuery.java`, `inventory/InventoryTraceQueryService.java`
- Test: `src/test/java/com/pms/inventory/InventoryTraceQueryLotsIT.java` (Docker, compile-only if Docker off)

**Interfaces:**
- Produces: `List<LotRef> InventoryTraceQuery.findLotsByIds(Collection<UUID> lotIds)` (one query; unknown ids are simply absent; empty input → empty list; `LotRef(id, itemId, lotNo, expiresAt, origin, status)` as today). Any test implementer of `InventoryTraceQuery` found by `grep -rn "InventoryTraceQuery" src/test` must be updated.

- [ ] **Step 1: Write the IT** (two lots + one unknown id → two refs; empty → empty). Compile only if Docker is off.
- [ ] **Step 2: Implement** `select id, item_id, lot_no, expires_at, origin, status from inv.lot where id in (:ids)` with `NamedParameterJdbcTemplate`.
- [ ] **Step 3: Run** `./mvnw -q test-compile` and the full non-Docker suite `./mvnw test "-Dtest=!*IT,!SsccTest"` → PASS.
- [ ] **Step 4: Commit** `git add -A fms-backend && git commit -m "batch lot lookup"`.

### Task 2: Lineage seams and adapters

**Files:**
- Create: `platform/trace/LotLineagePort.java`, `platform/trace/ReceiptLineagePort.java`, `wo/WorkOrderLineageAdapter.java`, `procurement/ReceiptLineageAdapter.java`
- Test: `src/test/java/com/pms/wo/WorkOrderLineageAdapterIT.java`, `src/test/java/com/pms/procurement/ReceiptLineageAdapterIT.java` (Docker, compile-only if Docker off)

**Interfaces:**
- Produces:
  - `interface LotLineagePort { record Edge(UUID woId, String woNo, UUID factoryId, UUID inputLotId, UUID outputLotId) { } List<Edge> downstream(Collection<UUID> inputLotIds, Set<UUID> visibleFactories); List<Edge> upstream(Collection<UUID> outputLotIds, Set<UUID> visibleFactories); }`. `downstream` returns one edge per (input lot in the given set) × (output lot of the same work order); `upstream` the mirror. Both return an empty list for empty or null inputs; they never return an edge whose input and output lot are the same lot; results are distinct and ordered by `woNo`, `inputLotId`, `outputLotId`.
  - `interface ReceiptLineagePort { record ReceiptSource(UUID lotId, UUID receiptId, String receiptNo, UUID supplierId, java.time.Instant postedAt) { } List<ReceiptSource> sourcesOf(Collection<UUID> lotIds); List<UUID> lotsReceivedFrom(UUID supplierId, java.time.Instant from, java.time.Instant to); }` (receipt must be `POSTED`; a lot received on several receipts yields several sources).
  - `WorkOrderLineageAdapter implements LotLineagePort` (SQL over `wo.wo_movement` joined to `wo.work_order`: inputs are `kind in ('ISSUE','CONSUME')` with `lot_id` not null, outputs `kind = 'OUTPUT'` with `lot_id` not null, `w.factory_id in (:factories)`); `ReceiptLineageAdapter implements ReceiptLineagePort` (SQL over `proc.goods_receipt_line.lot_id`, `proc.goods_receipt` `no`, `supplier_id`, `posted_at`, `status = 'POSTED'`). Both `@Service @Transactional(readOnly = true)`, package-private.

- [ ] **Step 1: Write the ITs**: a work order with inputs L1, L2 and outputs O1, O2 → `downstream([L1])` gives (L1,O1) and (L1,O2); `upstream([O1])` gives (L1,O1) and (L2,O1); a lot that is both input and output of one work order gives no self edge; another factory's work order is hidden; empty input → empty. Receipt: two posted lines of one supplier → `sourcesOf` returns both; a DRAFT receipt is ignored; `lotsReceivedFrom` honours the time range. Compile only if Docker is off.
- [ ] **Step 2: Implement** both adapters with `NamedParameterJdbcTemplate`.
- [ ] **Step 3: Run** `./mvnw -q test-compile`, `WorkOrderOwnershipTest`, `ProcurementOwnershipTest`, `StandaloneArchitectureTest` and the full non-Docker suite → PASS.
- [ ] **Step 4: Commit** `git add -A fms-backend && git commit -m "lot lineage seams and adapters"`.

### Task 3: Lineage walker (pure)

**Files:**
- Create: `trace/LineageWalker.java`
- Test: `src/test/java/com/pms/trace/LineageWalkerTest.java`

**Interfaces:**
- Produces: `LineageWalker.walk(Collection<UUID> seeds, Function<Set<UUID>, List<LotLineagePort.Edge>> nextHop, boolean forward, int maxDepth, int maxLots): Walk` with `record Walk(Map<UUID, Integer> depthByLot, List<LotLineagePort.Edge> edges, boolean truncated)`. Seeds have depth 0. For `forward` the frontier lots are edge inputs and new lots are edge outputs; for backward the mirror. Each lot is expanded once (cycle-safe); `maxDepth` hops at most; when adding a lot would exceed `maxLots` the walk stops, `truncated` is true and edges to lots that were not added are not returned. Duplicate edges are returned once. Null or empty seeds → a walk with no lots.

- [ ] **Step 1: Write failing tests**: chain A→B→C forward from A gives depths 0,1,2 and two edges; backward from C mirrors; diamond A→B, A→C, B→D, C→D lists D once with depth 2 and four edges; cycle A→B→A terminates with two lots and both edges; a self-loop edge is ignored; `maxDepth` 1 on a chain stops after B (no `truncated`); `maxLots` 3 on a fan-out of 10 stops with `truncated` true and exactly 3 lots; two seeds merge frontiers; empty seeds → empty; a hop function returning edges that do not touch the frontier is ignored.
- [ ] **Step 2: Run** `./mvnw test -Dtest=LineageWalkerTest` → FAIL. **Step 3: Implement** (BFS by levels; one `nextHop` call per level). **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "lineage walker"`.

### Task 4: Lot graph service and public seam

**Files:**
- Create: `platform/trace/LotLineage.java`, `trace/LotGraphService.java`
- Test: `src/test/java/com/pms/trace/LotGraphServiceUnitTest.java`

**Interfaces:**
- Consumes: Tasks 1–3, `InventoryTraceQuery.findLotsByIds` and `findLotStockLocations`, `ReceiptLineagePort.sourcesOf`.
- Produces: `interface LotLineage { enum Direction { FORWARD, BACKWARD, BLAST_RADIUS } record Node(UUID lotId, UUID itemId, String lotNo, String status, String origin, int depth, String role, java.util.List<StockSpot> stock, java.util.List<UUID> receiptIds) { } record StockSpot(UUID factoryId, UUID warehouseId, java.math.BigDecimal qtyOnHand) { } record GraphEdge(UUID fromLotId, UUID toLotId, UUID woId, String woNo) { } record Graph(java.util.List<Node> nodes, java.util.List<GraphEdge> edges, boolean truncated) { } Graph graph(java.util.Collection<UUID> seeds, Direction direction, int maxDepth, java.util.Set<UUID> visibleFactories); }`. `role` is `SEED`, `UPSTREAM`, `DOWNSTREAM` or `SIBLING`. `LotGraphService implements LotLineage` (package-private `@Service`, `@Transactional(readOnly = true)`): `maxDepth` clamped to 1..10 (default callers pass 5), 500 lots maximum; `FORWARD` = forward walk from the seeds; `BACKWARD` = backward walk; `BLAST_RADIUS` = backward walk from the seeds, then a forward walk from the seeds plus every upstream lot, merged; lots found only by the second forward walk (not seed, not downstream of a seed) get role `SIBLING`; lots reached backward get `UPSTREAM`. Nodes carry lot data (unknown lot ids are dropped), current stock spots with `qtyOnHand > 0` (`findLotStockLocations`, restricted to `visibleFactories`), and `receiptIds` for lots with `origin == RECEIPT` (from `sourcesOf`). Nodes are ordered by depth, then lot number; edges by work order number.

- [ ] **Step 1: Write failing tests** (fake ports, in-memory graph, fake inventory query): forward from a flour lot reaches the bulk lot and the packed lots; backward from a packed lot reaches bulk, flour and packaging lots, and the flour lot shows its receipt id; blast radius from a packed lot A (made from bulk B, bulk from flour F) also contains packed lot A2 (made from the same B) as `SIBLING` and does not mark A2 as `DOWNSTREAM`; roles of seed/upstream/downstream are right; unknown seed id → graph without nodes (no exception); visibility set is passed to the port on every hop; truncation is reported when more than the cap would be added (use a small cap through a package-private constructor parameter); `maxDepth` 0 or 99 are clamped; stock spots with zero quantity are dropped; two seeds work.
- [ ] **Step 2: Run** `./mvnw test -Dtest=LotGraphServiceUnitTest` → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; run `EngineBoundaryTest` and architecture tests too (add rules in Step 5).
- [ ] **Step 5: Extend `StandaloneArchitectureTest`:** `traceUsesOnlyPlatformAndInventoryQueries` (`com.pms.trace..` must not depend on `com.pms.wo..`, `procurement`, `qc`, `org`, `iam`, `packing`, `compliance`, `coldchain`) and `nobodyDependsOnTrace` (outside `com.pms.trace..` nothing may depend on it). Run `./mvnw test -Dtest=StandaloneArchitectureTest` → PASS.
- [ ] **Step 6: Commit** `git add -A fms-backend && git commit -m "lot graph service"`.

### Task 5: Graph endpoints

**Files:**
- Create: `db/migration/V44__trace_permissions.sql`, `trace/TraceController.java`, `trace/TraceDtos.java`
- Test: `src/test/java/com/pms/trace/TraceControllerUnitTest.java` (parameter handling only), `src/test/java/com/pms/trace/TraceApiIT.java` (Docker, compile-only if Docker off)

**Interfaces:**
- Consumes: `LotLineage`, `InventoryTraceQuery.findLotsByNo`, `ScopeGuard`/`ScopeContext.factoryIds("TRACE_VIEW")`.
- Produces: `V44` permission `TRACE_VIEW` (`SUPER_ADMIN`, `FACTORY_MANAGER`, `VIEWER`). `GET /api/v1/trace/lots/{lotId}/graph?direction=FORWARD|BACKWARD|BLAST_RADIUS&maxDepth=5` and `GET /api/v1/trace/lots/graph?lotNo=...&direction=...` (lot number lookup; ambiguity across items returns all matching lots as seeds). `@PreAuthorize("hasAuthority('TRACE_VIEW')")`. Unknown `direction` or non-numeric `maxDepth` → 400; `maxDepth` outside 1..10 is clamped by the service; an unknown lot id returns 404; an empty visible-factory set returns a graph without edges. The response is `LotLineage.Graph`.

- [ ] **Step 1: Write failing tests**: `TraceControllerUnitTest` — a small pure helper `TraceController.parseDirection(String)` accepts case-insensitive names, rejects unknown (`BusinessRuleException("DIRECTION_INVALID")`), defaults to `BOTH`? (no: default is `FORWARD`); `clampDepth(Integer)` null → 5, 0 → 1, 99 → 10. `TraceApiIT` (Docker): 403 without `TRACE_VIEW`, 404 for an unknown lot id, 400 for `direction=SIDEWAYS`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=TraceControllerUnitTest` → FAIL. **Step 3: Implement.** **Step 4: Run** unit tests, `MigrationFilesTest`, full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "trace graph endpoints"`.

### Task 6: Recall holds and blast-radius spreading

**Files:**
- Create: `qc/RecallHoldStore.java`, `qc/JdbcRecallHoldStore.java`, `qc/RecallHoldBlocker.java`
- Modify: `qc/RecallService.java`, `qc/RecallController.java`, `qc/QcPhase4bDtos.java`
- Test: `src/test/java/com/pms/qc/RecallHoldBlockerUnitTest.java`, `src/test/java/com/pms/qc/RecallSpreadUnitTest.java`, extend `src/test/java/com/pms/qc/RecallApiIT.java` (Docker, compile-only if Docker off)

**Interfaces:**
- Consumes: `LotLineage.graph(..., BLAST_RADIUS, ...)`, existing `RecallService` upsert helpers for findings (read `runTraceInternal` first and reuse its finding-upsert and log/audit code; do not change its current behaviour), `LotReleaseBlocker`.
- Produces:
  - `interface RecallHoldStore { Optional<String> activeHoldRecallNo(UUID lotId); }` (recall number of an active recall with a finding of this lot in `FOUND` or `QUARANTINED`; recall status `OPEN` or `ACTION_IN_PROGRESS`); JDBC implementation over `qc.recall` and `qc.recall_finding`.
  - `RecallHoldBlocker implements LotReleaseBlocker`: `blockReason(lotId)` → `"Lot is under recall " + recallNo + "; it can only be released after the recall is closed or the lot is returned, replaced or disposed"` or empty.
  - `POST /api/v1/qc/recalls/{id}/trace-blast-radius` body `{maxDepth}` (`QC_RECALL_MANAGE`): takes the recall's lot subjects (and the lots found by its existing findings) as seeds, calls `LotLineage` with `BLAST_RADIUS` and the caller's visible factories, then for every node that is not already a finding adds a `WAREHOUSE` finding per stock spot (or one finding with `qty 0` when the lot has no stock) with note `"blast radius: " + role`, and a `WO` finding per edge work order; appends a `TRACED_BLAST_RADIUS` log entry and an audit record. A CLOSED recall is rejected. The existing `quarantine` action then quarantines all of them (it already collects every finding lot). Response: the counts of findings added and whether the graph was truncated.

- [ ] **Step 1: Write failing tests**: `RecallHoldBlockerUnitTest` (in-memory store) — active hold → reason containing the recall number; none → empty; unknown lot → empty. `RecallSpreadUnitTest` (use the unit-testable seam you extract from `RecallService`: a method that turns a `LotLineage.Graph` plus the existing finding keys into the list of new findings to insert — pure, so testable) — graph with seed, upstream, sibling: sibling and upstream lots each get a WAREHOUSE finding per stock spot; a lot without stock gets one qty-0 finding; lots that already have a finding are not duplicated; work orders in the edges get one WO finding each; the seed lots themselves are not duplicated; a truncated graph is reported. `RecallApiIT` additions (Docker): 404 for an unknown recall, 409/422 for a CLOSED recall, 403 without `QC_RECALL_MANAGE`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=RecallHoldBlockerUnitTest,RecallSpreadUnitTest` → FAIL. **Step 3: Implement** (new blocker bean; new service method; new controller method).
- [ ] **Step 4: Run** the unit tests, `QcOwnershipTest`, `StandaloneArchitectureTest` (qc may use the new `LotLineage` seam; add it to the qc whitelist if the rule needs it) and the full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "recall holds and blast-radius spreading"`.

### Task 7: Seed doc and verification

**Files:**
- Modify: `docs/domain/seed-profiles.md`

**Interfaces:** documents the trace and recall flow: open a recall with a suspect lot as subject; `POST /api/v1/qc/recalls/{id}/trace` (forward, existing) or `/trace-blast-radius` (new); review findings; `POST /api/v1/qc/recalls/{id}/quarantine`; read the graph at `GET /api/v1/trace/lots/{lotId}/graph?direction=BLAST_RADIUS`; limits (per work order linkage, 5 hops default, 500 lots, only visible factories). Notes that a lot under an active recall cannot be released by any route.

- [ ] **Step 1: Add the section.**
- [ ] **Step 2: Final verification**: `./mvnw test "-Dtest=!*IT,!SsccTest"` → all pass; `./mvnw -q test-compile` → no errors; if Docker is available run `./mvnw test -Dtest=WorkOrderLineageAdapterIT,ReceiptLineageAdapterIT,InventoryTraceQueryLotsIT,TraceApiIT,RecallApiIT` → pass, otherwise record "not run".
- [ ] **Step 3: Commit** `git add -A docs fms-backend && git commit -m "document trace and recall flow"`.

---

## Self-Review Notes

- Spec coverage: forward and backward lot graph (T2–T5), raw and packaging lots, bulk batch, finished lot, pallet/stock (nodes carry stock spots) (T4), supplier receipt reach (T2, T4), quarantine propagation and recall impact (T6), closes the plan-4/5 gap "QA release cannot see recall holds" (T6 blocker covers every route through `LotStatusService`). Serial-level trace, shipment/store findings (dispatch removed), per-lot quantity attribution, dossiers: later plans.
- Type check: `LotLineagePort.Edge`, `ReceiptLineagePort.ReceiptSource`, `LineageWalker.Walk`, `LotLineage.Graph/Node/GraphEdge/StockSpot/Direction`, `RecallHoldStore` carry the same names wherever used.
- Known gaps carried: lineage is per work order (over-inclusive); issued-then-returned lots are still linked; packaging is traced only if it was issued through a work order; the existing `/api/v1/work-orders/trace` stays separate.
