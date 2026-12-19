# Food Screens Slice 2 — Lot Page Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give QA one page per lot showing its header, open flags, checks, holds and trace, plus a Lots list, backed by a lot detail read API.

**Architecture:** A new read model lives in the `trace` module, which may already read inventory (`InventoryTraceQuery`) and platform seams. It gathers the lot header from inventory, item names from `ItemQuery`, holds and compliance facts through a new `platform.compliance.LotComplianceLookup`, QC holds through a new `platform.qc.LotQcLookup`, the producing work orders from `LotLineagePort.upstream`, receipt lines from `ReceiptLineagePort`, and checks from `CalculationTraceReader`. Every factory-specific part is filtered to the caller's visible factories, as the trace graph already is. The web adds a `features/lots` folder: a list page, and a detail page with Checks, Holds and Trace tabs, using slice 1's `FlagChips` and `RuleResultCard`.

**Tech Stack:** Java 21, Spring Boot, JDBC, JUnit 5, AssertJ, MockMvc, Testcontainers (`PostgresIT`); React 19, MUI 9, React Query 5, react-router 7, vitest and Testing Library.

**Spec:** `docs/superpowers/specs/2026-12-18-food-screens-web-design.md` (slice 2 of 7: "Lot page (header, checks, holds, trace) + lot detail API + Lots list"). It builds on slice 1 (`FlagChips`, `RuleResultCard`, `flagLabel` in `fms-web/src/components/flags/`).

## Global Constraints
- ArchUnit (`StandaloneArchitectureTest`) stays green. `trace` must not depend on `wo`, `procurement`, `qc`, `org`, `iam`, `packing`, `compliance` or `coldchain`. It reaches them only through `platform.*` seams. Nobody depends on `trace`.
- The backend decides flags and blocking. The web never computes them.
- **Open flags** = the flags of the **latest run of each rule per subject** among the lot's checks (spec decision).
- **Checks scope** = traces whose subject is the lot (`LOT`), its receipt lines (`RECEIPT_LINE`), and the work orders that produced it (`WORK_ORDER`, `WO_OPERATION`, which both use the work order id). That is one hop, not the whole graph (spec decision).
- **Holds:** compliance holds can be overridden (existing `POST /api/v1/compliance/lot-holds/{lotId}/override`, `HALAL_OVERRIDE`, body `{ "reason": "…" }`). QC holds are read-only, with a link (spec decision).
- Permission for the lot endpoints and pages: `TRACE_VIEW` (held by SUPER_ADMIN, FACTORY_MANAGER, VIEWER).
- Writes send `Idempotency-Key`. No Flyway migration in this slice.
- Backend unit tests: `./mvnw -q test "-Dtest=!*IT"`. ITs need Docker. Before any Maven run, check that no other Maven process uses the same `fms-backend/target` (a parallel build deletes class files mid-compile).
- Web: `npx vitest run <path>`, `npx eslint .`, `npm run build` in `fms-web`. MUI 9 `Stack` takes layout props such as `flexWrap` and `alignItems` only through `sx`. vitest does not type-check, so run `npm run build` before each web commit.

## Review Focus
1. **A lot in several factories, a user who sees only one.** Stock, holds, checks and producing work orders from the hidden factory must not appear. The header still shows (it is not factory data), the same as the trace graph today. Covered in Task 4.
2. **A lot with no checks, no holds and no producing work order** (a fresh receipt lot). The page shows "No checks yet", "No holds" and a one-node trace, not an error. Covered in Task 6.
3. **A rule run twice on the same subject, first failing then passing.** Only the latest run's flags count as open. Covered in Task 3.
4. **A truncated trace graph.** The tree shows a "Graph cut at depth N — open the far lot to go further" note. Covered in Task 7.
5. **An override with an empty reason.** It is refused in the dialog before sending (the backend also refuses). Covered in Task 6.

---

### Task 1: Platform seams for compliance and QC facts about a lot

**Files:**
- Create: `fms-backend/src/main/java/com/pms/platform/compliance/LotComplianceLookup.java`
- Create: `fms-backend/src/main/java/com/pms/platform/qc/LotQcLookup.java`
- Create: `fms-backend/src/main/java/com/pms/compliance/LotComplianceLookupService.java`
- Create: `fms-backend/src/main/java/com/pms/qc/LotQcLookupService.java`
- Modify: `fms-backend/src/main/java/com/pms/platform/trace/ReceiptLineagePort.java`, and its implementer (find it with `grep -rn "implements ReceiptLineagePort"`)
- Test: `fms-backend/src/test/java/com/pms/trace/LotLookupsIT.java`

**Interfaces:**
- Produces:
  ```java
  // com.pms.platform.compliance
  public interface LotComplianceLookup {
      record HoldView(UUID lotId, UUID factoryId, UUID receiptLineId, List<String> flagCodes, String status /* OPEN|OVERRIDDEN */,
                      String overrideReason, Instant createdAt) { }
      record ItemCompliance(boolean halalRequired, boolean qaReleaseRequired, String bpomRegNo /* nullable */) { }
      List<HoldView> holdsFor(UUID lotId, Set<UUID> visibleFactories);
      ItemCompliance forItem(UUID itemId);           // defaults (false, false, null) when the item has no rows
  }
  // com.pms.platform.qc
  public interface LotQcLookup {
      record InspectionView(UUID id, String no, UUID factoryId, String inspectionType, String status) { }
      record RecallFindingView(UUID recallId, String recallNo, UUID factoryId, String status) { }
      List<InspectionView> inspectionsFor(UUID lotId, Set<UUID> visibleFactories);        // all statuses, newest first
      List<RecallFindingView> openRecallFindingsFor(UUID lotId, Set<UUID> visibleFactories); // status FOUND or QUARANTINED
  }
  // added to com.pms.platform.trace.ReceiptLineagePort
  List<UUID> receiptLineIdsOf(UUID lotId, Set<UUID> visibleFactories);
  ```
- `flagCodes` comes from `compliance.lot_hold.flag_codes`. Split it the way `JdbcLotHoldStore` reads it. Take the recall's factory from `qc.recall`.

- [ ] **Step 1: Write the failing IT** `LotLookupsIT` (extends `PostgresIT`, fixture style as in `ProcessApiIT`): two factories A and B, one lot.
  - `holdsForFiltersByFactory`: insert an OPEN `compliance.lot_hold` in A. Then `holdsFor(lot, {A})` has 1 entry with its flag codes split. `holdsFor(lot, {B})` is empty.
  - `forItemDefaultsWhenNoRows`: an item with no compliance rows gives `(false, false, null)`. With `item_compliance.halal_required = true` and `item_release_rule.bpom_reg_no = 'MD 123'`, it gives `(true, false, "MD 123")`.
  - `inspectionsAndOpenRecallFindings`: one FAILED inspection in A for the lot, and one recall finding QUARANTINED plus one CLEARED. Then `inspectionsFor(lot, {A})` has 1 entry, and `openRecallFindingsFor(lot, {A})` has only the QUARANTINED one.
  - `receiptLineIdsOfReturnsTheLinesThatReceivedTheLot`: receive the lot through the existing receipt posting path used by other procurement ITs. `receiptLineIdsOf(lot, {A})` contains that line, and `receiptLineIdsOf(lot, {B})` is empty.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=LotLookupsIT`. Expected: compile failure (interfaces missing).
- [ ] **Step 3: Implement** the two interfaces, the two JDBC services (`@Service`, package-private classes), and `receiptLineIdsOf` beside `sourcesOf`, using the same lot-to-receipt join.
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=LotLookupsIT,StandaloneArchitectureTest`. Expected: PASS.
- [ ] **Step 5: Commit** `"platform seams: lot compliance and QC lookups, receipt lines of a lot"`.

### Task 2: Inventory lot header

**Files:**
- Modify: `fms-backend/src/main/java/com/pms/inventory/InventoryTraceQuery.java`, `InventoryTraceQueryService.java`
- Test: `fms-backend/src/test/java/com/pms/trace/LotLookupsIT.java` (add a test)

**Interfaces:**
- Produces:
  ```java
  record LotHeader(UUID id, UUID itemId, String lotNo, String supplierLotNo, Instant manufacturedAt, Instant expiresAt,
                   String origin, String status) { }
  Optional<LotHeader> findLotHeader(UUID lotId);
  ```
- [ ] **Step 1: Add the failing test** `lotHeaderReadsAllColumns`. Insert a lot with `supplier_lot_no`, `manufactured_at` and `expires_at`. Every field matches. An unknown id gives `Optional.empty()`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=LotLookupsIT`. Expected: compile failure.
- [ ] **Step 3: Implement** with one select on `inv.lot`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `"inventory lot header query"`.

### Task 3: Lot checks and open flags (pure logic)

**Files:**
- Create: `fms-backend/src/main/java/com/pms/trace/LotChecks.java`
- Test: `fms-backend/src/test/java/com/pms/trace/LotChecksUnitTest.java`

**Interfaces:**
- Consumes: `CalculationTraceReader.TraceView`.
- Produces (package-private):
  ```java
  final class LotChecks {
      record Subject(String type, UUID id, UUID factoryId) { }
      record CheckRow(UUID traceId, String ruleCode, String subjectType, UUID subjectId, int profileVersion,
                      Instant deviceTime, Instant serverReceivedAt, Object inputs, Object metrics, List<FlagView> flags) { }
      record FlagView(String code, String severity) { }
      record OpenFlag(String code, String severity, String ruleCode, UUID traceId, String subjectType) { }
      /** Merges per-subject trace lists newest-first by serverReceivedAt, de-duplicated by trace id, cut to limit. */
      static List<CheckRow> merge(List<List<CheckRow>> perSubject, int limit);
      /** Flags of the newest row per (ruleCode, subjectType, subjectId), ordered BLOCK, WARN, INFO, then code. */
      static List<OpenFlag> openFlags(List<CheckRow> rows);
  }
  ```
- [ ] **Step 1: Write the failing tests:**
  - `latestRunPerRuleAndSubjectWins`: BRINE on LOT x, run 1 at 10:00 with `UNDER_SALTED_SPOILAGE_RISK`/BLOCK and run 2 at 10:05 with no flags. Then `openFlags` is empty.
  - `sameRuleOnDifferentSubjectsBothCount`: BRINE on LOT x (BLOCK) and BRINE on WORK_ORDER w (WARN). Both flags are returned, BLOCK first.
  - `mergeOrdersNewestFirstAndCutsToLimit`: 3 lists of 2 rows each, limit 4. That gives 4 rows, newest first. A trace id that appears twice is kept once.
  - `emptyInputGivesEmptyOutput`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=LotChecksUnitTest`. Expected: compile failure.
- [ ] **Step 3: Implement** `LotChecks`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `"lot checks merge and open flags"`.

### Task 4: Lot detail and lot checks endpoints

**Files:**
- Create: `fms-backend/src/main/java/com/pms/trace/LotDetailService.java`, `LotController.java`, `LotDtos.java`
- Test: `fms-backend/src/test/java/com/pms/trace/LotApiIT.java`

**Interfaces:**
- Consumes: Tasks 1–3, `InventoryTraceQuery.findLotStockLocations`, `ItemQuery.find`, `LotLineagePort.upstream`, `CalculationTraceReader.forSubject`, `RuleParamCatalog.ruleCodes()` (all rule codes), `ScopeGuard`.
- Produces (JSON, consumed by Tasks 5–7):
  - `GET /api/v1/lots/{id}` (`TRACE_VIEW`). Unknown id → 404 `"Lot not found"`.
    ```
    LotDetail {
      header: { id, itemId, itemCode, itemName, lotNo, supplierLotNo, manufacturedAt, expiresAt, origin, status },
      compliance: { halalRequired, qaReleaseRequired, bpomRegNo },
      stock: [ { factoryId, warehouseId, binId, qty } ],
      producedBy: [ { woId, woNo, factoryId } ],
      openFlags: [ OpenFlag ],
      holds: [ { kind: "COMPLIANCE"|"LOT_STATUS"|"INSPECTION"|"RECALL", refId, refNo, factoryId, status, codes: [string], overridable } ]
    }
    ```
  - `GET /api/v1/lots/{id}/checks?limit=50` (`TRACE_VIEW`, limit clamped 1..100) → `CheckRow[]`.
- Holds rules:
  - COMPLIANCE: one per OPEN `HoldView`, with `overridable = true`. OVERRIDDEN holds are left out.
  - LOT_STATUS: one when the lot status is `QUARANTINE`, `REJECTED` or `EXPIRED`, with `refId = lot id` and `factoryId = null`.
  - INSPECTION: one per inspection with status `OPEN` or `FAILED`.
  - RECALL: one per open recall finding.
  - Only COMPLIANCE is overridable.
- Subjects for checks:
  - `LOT` (lot id) in each visible factory where the lot has stock, a hold, an inspection or a producing work order.
  - `RECEIPT_LINE` for each `receiptLineIdsOf`, in the hold's factory, or in each visible factory when there is no hold.
  - `WORK_ORDER` and `WO_OPERATION` for each producing work order, in its factory.
  - Read each subject with `forSubject(factory, type, id, RuleParamCatalog.ruleCodes(), 100)`, then `LotChecks.merge`. Open flags come from the merged list before it is cut to `limit`.
- Visible factories: `scope.current().factoryIds("TRACE_VIEW")`. The header and compliance are always returned. Everything else is filtered.

- [ ] **Step 1: Write the failing IT** `LotApiIT`, with factories A and B, a viewer scoped to A, and an admin:
  - `unknownLotIs404`.
  - `freshReceiptLotHasEmptySections`: lot with stock in A only, no traces. 200, with `openFlags`, `holds` and `producedBy` empty, and `stock` of length 1.
  - `openFlagsComeFromLatestRun`: append two BRINE traces on `LOT` in A through `ProcessCheckService`'s HTTP endpoint (`POST /api/v1/process/rule-checks`, as `ProcessApiIT` does): first failing (salt 1, water 99), then passing. `openFlags` is empty, and `/checks` returns 2 rows, newest first.
  - `holdsListKindsAndOverridable`: an OPEN compliance hold in A plus lot status `QUARANTINE`. `holds` has COMPLIANCE (`overridable=true`) and LOT_STATUS (`overridable=false`).
  - `hiddenFactoryDataIsFiltered`: the lot has stock and an OPEN hold in B. The viewer scoped to A gets 200, with `stock` and `holds` holding no B entries, and the header present.
  - `producingWorkOrderChecksAreIncluded`: use the WO output fixture from an existing WO IT (`OperationalReportsApiIT` or `ProductionPlanApiIT` style) and run a `WORK_ORDER` process check on that WO. The output lot's `/checks` includes it, and `producedBy` lists the WO.
  - `withoutTraceViewIs403`: a role with no permissions (insert `iam.role` as `ProfileApiIT.listsProfileRuleCatalog` does).
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=LotApiIT`. Expected: FAIL (404 on every path).
- [ ] **Step 3: Implement** `LotDtos`, `LotDetailService` and `LotController` (`@RequestMapping("/api/v1/lots")`).
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=LotApiIT,LotLookupsIT,StandaloneArchitectureTest`. Expected: PASS.
- [ ] **Step 5: Commit** `"lot detail and lot checks endpoints"`.

### Task 5: Lots list page (web)

**Files:**
- Create: `fms-web/src/features/lots/types.ts`, `api.ts`, `hooks.ts`, `LotListPage.tsx`
- Modify: `fms-web/src/App.tsx` (routes), `fms-web/src/lib/navigation.ts` (Quality ▸ "Lots", path `/lots`, permission `TRACE_VIEW`)
- Test: `fms-web/src/features/lots/LotListPage.test.tsx`; update `fms-web/src/lib/navigation.test.ts` if it pins entries.

**Interfaces:**
- Produces:
  ```ts
  export interface LotRow { id: string; itemId: string; itemCode: string; lotNo: string; manufacturedAt: string | null; expiresAt: string | null; status: string }
  export interface LotDetail { /* exactly the Task 4 JSON */ }
  export interface CheckRow { /* Task 4 CheckRow */ }
  export interface OpenFlag { code: string; severity: string; ruleCode: string; traceId: string; subjectType: string }
  export interface LotHold { kind: "COMPLIANCE" | "LOT_STATUS" | "INSPECTION" | "RECALL"; refId: string; refNo: string | null; factoryId: string | null; status: string; codes: string[]; overridable: boolean }
  export const lotsApi: {
    list(params: { itemId?: string; page?: number }): Promise<LotRow[]>;  // GET /api/v1/stock/lots
    get(id: string): Promise<LotDetail>;                                   // GET /api/v1/lots/{id}
    checks(id: string, limit?: number): Promise<CheckRow[]>;               // GET /api/v1/lots/{id}/checks
    graph(id: string, direction: "FORWARD" | "BACKWARD"): Promise<LotGraph>; // GET /api/v1/trace/lots/{id}/graph
    overrideHold(lotId: string, reason: string, idempotencyKey: string): Promise<unknown>; // POST /api/v1/compliance/lot-holds/{lotId}/override
  };
  export function useLot(id: string); export function useLotChecks(id: string); export function useLotGraph(id: string, direction: "FORWARD" | "BACKWARD");
  ```
  `LotGraph` mirrors `LotLineage.Graph` (`nodes`, `edges`, `truncated`).
- The list shows columns lot no, item code, status chip, manufactured, expires. A client-side status filter (All / Available / Quarantine / Rejected / Expired) works on the loaded page. Rows are sorted by expiry, soonest first, with no-expiry lots last. Each row links to `/lots/:id`. An item picker filter is deferred to a later slice: the spec lists item and expiry filters, but the web has no shared item picker yet.

- [ ] **Step 1: Write the failing tests:** the list renders rows from a mocked `lotsApi.list`; the status filter "Quarantine" hides AVAILABLE rows; clicking a lot number goes to `/lots/l1` (use `renderWithProviders` with `path="/lots"` and assert the "elsewhere" route or a stub route for `/lots/:id`); and with no rows it shows "No lots".
- [ ] **Step 2: Run** `npx vitest run src/features/lots`. Expected: FAIL (module missing).
- [ ] **Step 3: Implement** the files, route and nav entry.
- [ ] **Step 4: Run** `npx vitest run src/features/lots src/lib`, `npx eslint .` and `npm run build`. Expected: PASS and clean.
- [ ] **Step 5: Commit** `"lots list page"`.

### Task 6: Lot page — header, Checks and Holds tabs (web)

**Files:**
- Create: `fms-web/src/features/lots/LotDetailPage.tsx`, `LotChecksTab.tsx`, `LotHoldsTab.tsx`, `OverrideHoldDialog.tsx`
- Modify: `fms-web/src/App.tsx` (route `/lots/:id`, `TRACE_VIEW`)
- Test: `fms-web/src/features/lots/LotDetailPage.test.tsx`

**Interfaces:**
- Consumes: Task 5 hooks and types; `FlagChips` and `RuleResultCard` from `components/flags`.
- Header:
  - lot no, item code and name, status chip, and dates.
  - "BPOM {bpomRegNo}" when set.
  - "Halal required" when true.
  - "Open flags:" followed by `FlagChips` of `openFlags`, or "No open flags".
- Tabs: **Checks | Holds | Trace**. Pack & release and Cold chain come in slices 5 and 6.
- Checks tab:
  - one row per check: rule code, subject type, device time, `FlagChips dense`.
  - Expanding a row shows `RuleResultCard` built from the row (`blocking` = any BLOCK flag), plus the raw inputs as a key/value table.
  - With no checks it shows "No checks yet".
- Holds tab:
  - one row per hold: kind, ref no, codes as `FlagChips` with severity `BLOCK`, status.
  - COMPLIANCE rows show **Override** only when the user has `HALAL_OVERRIDE`.
  - Other kinds link to `/quality/inspections/:refId` (INSPECTION) or `/quality/recalls/:refId` (RECALL). LOT_STATUS rows have no link.
  - With no holds it shows "No holds".
- Override dialog: a required reason (it refuses blank or whitespace with "Give a reason") and a new `crypto.randomUUID()` idempotency key per open. On success it closes and invalidates the `useLot` query.

- [ ] **Step 1: Write the failing tests** (mock `./api`, set permissions through `useAuthStore` as `StationPage.test.tsx` does):
  - the header shows the lot no, "BPOM MD 123" and an open-flag chip, with an accessible name ending in "(blocks)" for a BLOCK flag;
  - an empty lot shows "No open flags", "No checks yet", and after clicking Holds, "No holds";
  - the Checks row expands to show the metrics from `RuleResultCard`;
  - Override is hidden without `HALAL_OVERRIDE` and shown with it;
  - submitting a blank reason shows "Give a reason" and does not call `overrideHold`; a real reason calls it with `(lotId, reason, <uuid>)`;
  - an INSPECTION hold links to `/quality/inspections/i1`.
- [ ] **Step 2: Run** `npx vitest run src/features/lots`. Expected: FAIL.
- [ ] **Step 3: Implement** the files.
- [ ] **Step 4: Run** `npx vitest run src/features/lots`, `npx eslint .` and `npm run build`. Expected: PASS and clean.
- [ ] **Step 5: Commit** `"lot page with checks and holds"`.

### Task 7: Trace tab (web)

**Files:**
- Create: `fms-web/src/features/lots/LotTraceTab.tsx`, `fms-web/src/features/lots/traceTree.ts`
- Test: `fms-web/src/features/lots/traceTree.test.ts`, `fms-web/src/features/lots/LotTraceTab.test.tsx`

**Interfaces:**
- Produces:
  ```ts
  export interface TreeNode { lotId: string; lotNo: string; itemId: string; status: string; woNo: string | null; children: TreeNode[]; repeat: boolean }
  /** Builds the upstream (BACKWARD) or downstream (FORWARD) tree from a graph, rooted at rootLotId.
   *  Edges point input→output: upstream children are edge.from where edge.to = node; downstream children are edge.to where edge.from = node.
   *  A lot already on the current path is added once with repeat=true and no children (no cycles); a lot seen in another branch is expanded again. */
  export function buildTree(graph: LotGraph, rootLotId: string, direction: "FORWARD" | "BACKWARD"): TreeNode;
  ```
- The tab has a toggle, **Made from** (BACKWARD) or **Used in** (FORWARD), defaulting to Made from. It shows an indented list: each line has the lot no linked to `/lots/:id`, a status chip, and "via WO-…" when reached through a work order. When `graph.truncated` is true it shows the note "Graph cut at depth 5 — open the far lot to go further" (5 = the backend default `TraceController.DEFAULT_DEPTH`).

- [ ] **Step 1: Write the failing tests:**
  - `traceTree.test.ts`:
    - flour → dough (WO-1) → wafer (WO-2): BACKWARD from wafer gives wafer › dough (woNo WO-2) › flour (woNo WO-1);
    - FORWARD from flour gives the mirror;
    - a diamond (flour feeds dough1 and dough2, both feed wafer) BACKWARD from wafer shows flour under both doughs;
    - a cycle a→b→a marks the repeat and stops.
  - `LotTraceTab.test.tsx`:
    - renders the BACKWARD tree from a mocked `lotsApi.graph`;
    - the toggle to "Used in" calls `graph(id, "FORWARD")`;
    - a truncated graph shows the cut note;
    - a lot with no edges shows only itself.
- [ ] **Step 2: Run** `npx vitest run src/features/lots`. Expected: FAIL.
- [ ] **Step 3: Implement** `traceTree.ts` and `LotTraceTab.tsx`, and mount the tab in `LotDetailPage`.
- [ ] **Step 4: Run** `npx vitest run src/features/lots`, `npx eslint .` and `npm run build`. Expected: PASS and clean.
- [ ] **Step 5: Commit** `"lot trace tab"`.

### Task 8: Slice check
- [ ] **Step 1:** In `fms-backend`, run `./mvnw -q test "-Dtest=!*IT"`, then `./mvnw -q test -Dtest=LotApiIT,LotLookupsIT,ProcessApiIT,StandaloneArchitectureTest`. Expected: all PASS.
- [ ] **Step 2:** In `fms-web`, run `npx vitest run`, `npx eslint .` and `npm run build`. Expected: PASS. Two older tests time out under full-suite load on `main` (`ShiftsPage` "allows creating a shift…", `WorkOrderExecution` "starts a released order…"). They are being fixed in a separate session. Any other failure counts.
