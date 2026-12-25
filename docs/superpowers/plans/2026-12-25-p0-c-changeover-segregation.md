# P0-C: Changeover Verification and Halal/Allergen Segregation

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A work order cannot start on a line that needs cleaning, or use a material its product must not contain.

**Architecture:** Items get a Halal segment and allergen codes. A segregation check runs at work order release; a changeover gate runs inside `startOrder`, so start, issue and output all pass through it. The line is the workstation.

**Tech Stack:** Java, Spring Boot, JDBC, Flyway, React, MUI, Vitest.

**Spec:** `about_project.md` §5.1, lines "Wire `ChangeoverRule` & Halal line segregation" and "FEFO-with-rules material reservations".

## Order and collisions

- Start **after `packaging-p4` is merged**: it changes `WorkOrderExecutionService`, `RuleParamCatalog` and `flagLabels.ts`.
- Migration number: the next free one. `packaging-p4` holds V51.
- Run `git log --all --oneline -- fms-backend/src/main/resources/db/migration` before naming it.

## Decisions to confirm before starting

1. **Line = workstation.** A work order whose operations name no workstation is not gated. This fails open.
2. **NON_HALAL → HALAL always needs a verified clean**, even with no `CHANGEOVER` profile.
3. **Allergen rules need an active `CHANGEOVER` profile** for the factory. Without one, only rule 2 applies.
4. **Allergen segregation on materials** means: a component's allergens must be a subset of the finished item's declared allergens. A Halal-required product takes no `NON_HALAL` component.
5. A clean is signed by someone with `QA_RELEASE`.

## Global Constraints

- Segments: `HALAL` (default), `NON_HALAL`. Tags: the segment, plus `ALG:<CODE>` per allergen, upper case.
- `ChangeoverRule` stays pure; no change to its input record.
- `ALLERGEN_CHANGEOVER_BLOCK` (BLOCK) always refuses. `WET_CLEAN_REQUIRED` (WARN) also refuses at the gate.
- A clean counts only if signed after the previous order's last start, issue or output on that workstation.
- Notes are at least 10 characters.

## Review Focus

- Two orders starting on one workstation at the same moment: one waits (advisory lock on the workstation).
- An allergen present in both the previous and the next product needs no clean for that allergen.
- Restarting or issuing to an order already `IN_PROGRESS` is not gated again.
- An item with no compliance row is `HALAL` with no allergens.
- Allergens or segment edited after release: `startOrder` rechecks materials.

---

### Task 1: Item segment and allergens

**Files:**
- Create: `db/migration/V<next>__item_segregation.sql`
- Modify: `compliance/ComplianceDtos.java`, `ComplianceStore.java`, `JdbcComplianceStore.java`, `ComplianceController.java`, `ComplianceDevSeed.java`
- Create: `platform/compliance/ItemSegregationQuery.java`
- Test: `compliance/ItemSegregationIT.java`

**Interfaces:**
- Produces: columns `compliance.item_compliance.halal_segment varchar(10) not null default 'HALAL' check (halal_segment in ('HALAL','NON_HALAL'))`, `allergens text[] not null default '{}'`.
- Produces: `record Segregation(boolean halalRequired, String halalSegment, Set<String> allergens)`; `Segregation ItemSegregationQuery.of(UUID itemId)`.
- Produces: `ItemFlagRequest(boolean halalRequired, String halalSegment, List<String> allergens)`; null segment or list keeps the stored value.

- [ ] **Step 1:** Failing tests: `defaultsToHalalWithNoAllergens`, `savesAndUpperCasesAllergens`, `omittedFieldsAreKept`, `halalRequiredWithNonHalalSegmentIsRefused` (`SEGMENT_CONFLICT`).
- [ ] **Step 2:** `./mvnw test -Dtest=ItemSegregationIT` → FAIL. **Step 3:** Implement. **Step 4:** → PASS.
- [ ] **Step 5:** `git commit -m "compliance: halal segment and allergens per item"`

### Task 2: Material segregation at release and start

**Files:**
- Create: `wo/MaterialSegregation.java`
- Modify: `wo/WorkOrderService.java` (`release`), `wo/WorkOrderExecutionService.java` (`startOrder`)
- Test: `wo/MaterialSegregationUnitTest.java`, `wo/MaterialSegregationIT.java`

**Interfaces:**
- Consumes: `ItemSegregationQuery`.
- Produces: `List<String> MaterialSegregation.problems(UUID productItemId, List<UUID> componentItemIds)`; exception code `MATERIAL_SEGREGATION`, message joins all problems.

- [ ] **Step 1:** Failing tests: `nonHalalComponentInHalalProductIsRefused`, `undeclaredAllergenIsNamed`, `declaredAllergenPasses`, `everyProblemIsListed`; IT `releaseIsRefused`, `startRechecks`.
- [ ] **Step 2:** → FAIL. **Step 3:** Implement. **Step 4:** `./mvnw test -Dtest=MaterialSegregation*` → PASS.
- [ ] **Step 5:** `git commit -m "wo: refuse materials the product must not contain"`

### Task 3: Changeover gate and clean sign-off

**Files:**
- Create: `db/migration/V<next>__line_clean.sql`, `wo/ChangeoverService.java`, `wo/ChangeoverController.java`
- Modify: `wo/WorkOrderExecutionService.java` (`startOrder`)
- Test: `wo/ChangeoverServiceUnitTest.java`, `wo/ChangeoverIT.java`

**Interfaces:**
- Produces: `wo.line_clean(id uuid, factory_id uuid, workstation_id uuid, note varchar(500), trace_id uuid null, verified_by uuid, verified_at timestamptz)`.
- Produces: `record LineStatus(UUID workstationId, String workstationCode, String previousWoNo, List<String> flags, boolean cleanSigned, boolean blocked)`.
- Produces: `GET /api/v1/work-orders/{id}/changeover` → `List<LineStatus>`; `POST /api/v1/work-orders/{id}/changeover/cleans` with `{workstationId, note, traceId?}`.
- Produces: `void ChangeoverService.requireStartable(UUID woId)`; exception code `CHANGEOVER_REQUIRED`.
- Consumes: `ChangeoverRule.evaluate`, `ProcessProfileService.getFor(factoryId, "CHANGEOVER", null, date)`, `ItemSegregationQuery`.

**Tags:** for an order, union over the finished item and its `wo_material_requirement` items. Before calling the rule, drop from `previousTags` every `ALG:` tag also in `nextTags`. "Previous order" = the newest other order with `actual_start` that has an operation on the workstation.

- [ ] **Step 1:** Failing tests: `nonHalalThenHalalNeedsACleanWithNoProfile`, `signedCleanAllowsStart`, `cleanSignedBeforeThePreviousActivityDoesNotCount`, `sharedAllergenNeedsNoClean`, `incompatiblePairBlocksEvenWhenCleaned`, `noPreviousOrderPasses`, `issueAndOutputAreGatedToo`, `cipTraceOfAFailedRunIsRefused` (a `traceId` must be a `CIP_VERIFIED` trace of the same factory), `signingNeedsQaRelease`.
- [ ] **Step 2:** → FAIL. **Step 3:** Implement; audit `LINE_CLEAN_SIGNED`. **Step 4:** `./mvnw test -Dtest=Changeover*,StandaloneArchitectureTest` → PASS.
- [ ] **Step 5:** `git commit -m "wo: gate work order start on line changeover"`

### Task 4: Rule catalog

**Files:**
- Modify: `process/RuleRegistry.java`
- Test: `process/ProcessCheckServiceUnitTest.java`

- [ ] **Step 1:** Failing test `changeoverRunsByCode`: `add(new ChangeoverRule(), ChangeoverInput.class)` is reachable, catalog lists `previousTags`, `nextTags`, `wetCleanDone`, and an incompatible pair returns `blocking = true`.
- [ ] **Step 2:** → FAIL. **Step 3:** Register; teach `RuleInputCatalog` `Set<String>` if it rejects it. **Step 4:** → PASS. **Step 5:** `git commit -m "process: register the changeover rule"`

### Task 5: Web

**Files:**
- Modify: `fms-web/src/features/wo/WorkOrderDetailPage.tsx`, the item detail compliance form under `features/items/`, `components/flags/flagLabels.ts`
- Create: `features/wo/ChangeoverCard.tsx`, `ChangeoverCard.test.tsx`

- [ ] **Step 1:** Failing tests: `showsNothingWhenNoLineIsBlocked`, `listsBlockedLinesWithThePreviousOrder`, `signsACleanWithANote`, `hidesSigningWithoutQaRelease`, `savesSegmentAndAllergens`.
- [ ] **Step 2–4:** fail, implement, `npx vitest run && npx eslint . && npm run build` → PASS.
- [ ] **Step 5:** `git commit -m "web: line changeover and item segregation"`

## Closing check

- [ ] `./mvnw clean test` → BUILD SUCCESS.
- [ ] Tick both lines in `about_project.md` §5.1.
