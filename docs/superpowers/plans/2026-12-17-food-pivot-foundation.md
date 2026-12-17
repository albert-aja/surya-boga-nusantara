# Food Pivot Foundation Implementation Plan (Cleanup + Engine Core)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove the out-of-scope dispatch / SMS-integration code, then add the `engine` package (versioned `ProcessProfile`, immutable `CalculationTrace`, three rule patterns) proven by one small reference rule per pattern.

**Architecture:** Keep the existing Spring Boot modular monolith (`fms-backend`, package `com.pms`). Rules are pure Java functions with no Spring/JPA imports; a thin `RuleRunner` service loads a pinned profile, runs the rule, and appends a `CalculationTrace` row. Migrations are append-only (`V31+`).

**Tech Stack:** Java 21, Spring Boot, Postgres 16 + Flyway, JUnit 5, ArchUnit, Testcontainers (`*IT` need Docker). Web: React + vitest. 

**Spec:** `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md`

**Plan series:** this is plan 1 of 2. Plan 2 (written after this lands) is Slice 1: receive → AQL/`a_w` → Halal gate → mix → bake → buy packaging → pack retail+bulk with BPOM metadata → FEFO → trace. Segregation, dossiers and other rule families follow later.

## Global Constraints

- Migrations are append-only: new files `V31__…sql` and up; never edit `V1`–`V30`.
- No dispatch, shipment, freight, retail, selling price, P&L, or SMS link remains in running code.
- Rules are pure functions of (readings, profile) → (metrics, flags); persistence and cost impact happen outside the rule.
- Parameters (thresholds, tables, z-values) live in `ProcessProfile` rows, never as constants in rule code.
- `CalculationTrace` is immutable once written; each row stores inputs, formula steps, profile id + version, derived metrics, cost impact, flags, device time and server receive time.
- Profile version is pinned at work-order start (pinning is used in plan 2; here the runner takes an explicit profile id).
- Java package `com.pms` and "PMS" wording are NOT renamed in this plan.
- Existing ArchUnit tests under `fms-backend/src/test/java/com/pms/architecture` must stay green.

## Review Focus

- Profile with `effective_from` in the future must not be selectable as "current" (expect: runner rejects with a clear error).
- Two profile versions for one rule code and factory: runner must use exactly the requested id, never "latest" silently.
- Rule input with zero sample size or negative reading (expect: rule returns a flag/validation error, never divides by zero or throws NPE).
- Attempt to UPDATE or DELETE a `calculation_trace` row (expect: database rejects it).
- Removal of integration code must not leave approvals, cost finalization or ops health broken (expect: they run without the outbox).

---

## File Structure

- Delete (backend): `platform/integration/*`, `inventory/Shipment*`, `cost/CostIntegrationPortAdapter.java`, matching tests, `V22`/`V26`-related web and ops files.
- Modify: `cost/ProductionCostService.java`, `cost/StandardCostService.java` (drop outbox publish), `platform/ops/OpsHealthService.java` + `OpsHealthDtos.java` + `PmsOperationalHealthIndicator.java` (drop outbox metrics), `platform/identity/SecurityConfig.java` (drop `/integration/v1/**`), `inventory/MovementKind.java` and `InventoryPostingService.java` (shipment references), `inventory/InventoryReport*.java`, `procurement/SupplierReturn*` (only if they reference shipments), `application.yml` (integration props), `docker-compose.yml`, `README.md`.
- Create: `fms-backend/src/main/java/com/pms/engine/**` (below), migrations `V31`, `V32`, `V33`.

---

### Task 1: Cut dispatch, SMS integration and contracts (backend)

**Files:**
- Delete: `fms-backend/src/main/java/com/pms/platform/integration/` (whole package), `inventory/Shipment{Controller,Dtos,IntegrationPortAdapter,Service,Validation}.java`, `cost/CostIntegrationPortAdapter.java`
- Delete tests: `src/test/java/com/pms/platform/integration/*`, `inventory/Shipment*`, 
- Modify: files listed in File Structure
- Create: `src/main/resources/db/migration/V31__drop_dispatch_and_integration.sql`
- Delete: `contracts/`, `ops/integration-verify-drill.ps1`, `ops/integration-verify-drill.sh`, `docs/runbooks/04-cross-system-integration-and-chaos-drill.md`, `.github/workflows/contracts.yml`

**Interfaces:**
- Consumes: nothing from other tasks.
- Produces: a backend with no `com.pms.platform.integration` package; `V31` leaves no `integ` schema, no shipment/ship-to-party tables, no `SHIP_*` / `INTEG_*` permissions or role links.

- [ ] **Step 1: Baseline.** Run `./mvnw -q test` in `fms-backend`. Record the passing count (README says 148 non-Docker tests). If the build already fails, stop and report: this plan assumes a green start.
- [ ] **Step 2: Write the guard test** `src/test/java/com/pms/architecture/NoDispatchOrIntegrationTest.java` (ArchUnit): no class in `com.pms..` depends on a package matching `com.pms.platform.integration..`, and no class name starts with `Shipment`. Run it: expect FAIL.
- [ ] **Step 3: Remove code.** Delete the files listed. In `ProductionCostService` remove `OutboxService outbox` field, constructor parameter, and the methods `publishProductionOutbox` (+ its two call sites); in `StandardCostService` remove `outbox` and `publishStandardOutbox` (+ call site). Keep all cost math and events published through `ApplicationEventPublisher`.
- [ ] **Step 4: Ops health.** In `OpsHealthService`/`OpsHealthDtos`/`PmsOperationalHealthIndicator` delete outbox metrics (`readOutboxMetrics`, `OutboxMetrics`, `pendingOutbox`, `deadOutbox`); `deriveOverallStatus(boolean dbUp, boolean storageWritable, List<JobRunEntry> recentJobs)` loses the dead-outbox argument. Update its unit test.
- [ ] **Step 5: Security + shipments in inventory.** Remove the `/integration/v1/**` matcher in `SecurityConfig`. Remove shipment-only values in `MovementKind` and shipment branches in `InventoryPostingService` and `InventoryReport*`; if a movement kind is also used by non-shipment code, keep it. Fix `InventoryOwnershipTest` expectations that mention shipment tables. Check `SupplierReturn*` and `V19` references: keep supplier returns, remove only shipment coupling.
- [ ] **Step 6: Migration `V31__drop_dispatch_and_integration.sql`.** Read `V4`, `V22`, `V26` and `V2`; write drops for: all `integ.*` tables and the `integ` schema, shipment / ship-to-party tables created in `V22`, `V26` tables, plus `delete from role_permission` and `delete from permission` for codes `SHIP_*`, `INTEG_*`. Use `drop … if exists … cascade`. Plain drops (no live data, per spec).
- [ ] **Step 7: Config and repo files.** Remove integration properties from `application.yml` and `IntegrationProperties` use; delete `contracts/`, the two drill scripts, runbook `04`, and `.github/workflows/contracts.yml`; in `docker-compose.yml` fix paths `./pms-backend`→`./fms-backend`, `./pms-web`→`./fms-web` and drop any SMS/contracts mounts; update `README.md` and `docs/architecture/README.md` to say SMS integration and dispatch were removed (2026-12-17).
- [ ] **Step 8: Verify.** `./mvnw -q test` → all remaining tests pass, guard test passes. `grep -ri "integration\|shipment\|outbox" src/main` shows only unrelated words (comments). Confirm Flyway applies `V1`–`V31` on a fresh DB if Docker is available: `./mvnw -q -Dtest=PmsApplicationIT test`; otherwise state it was not run.
- [ ] **Step 9: Commit** `git add -A fms-backend contracts ops docs .github docker-compose.yml README.md && git commit -m "remove dispatch and SMS integration"`.

### Task 2: Cut dispatch and integration from web and mobile

**Files:**
- Delete: `fms-web/src/features/shipping/`, `fms-web/src/features/integration/`
- Modify: `fms-web/src/App.tsx` (routes at the `shipping/*` and `admin/integration` lines and their lazy imports), the navigation/menu file that lists those routes, permission constants for `SHIP_*` / `INTEG_*`
- Check: `fms-mobile/lib` for shipment or integration references (remove if found)

**Interfaces:**
- Consumes: Task 1 (backend endpoints gone).
- Produces: web and mobile builds with no dispatch/integration UI.

- [ ] **Step 1: Failing check.** In `fms-web` run `grep -rn "features/shipping\|features/integration\|SHIP_VIEW\|INTEG_VIEW" src` and note hits (expected: several).
- [ ] **Step 2: Delete and unwire.** Remove the two feature folders, the six lazy imports/routes in `App.tsx`, nav entries, and permission constants. Search tests and fixtures for removed names.
- [ ] **Step 3: Verify.** `npm run lint`, `npx tsc -b`, `npm test -- --run`, `npm run build` all pass; the grep from Step 1 returns nothing. In `fms-mobile` run `flutter analyze --no-pub` → 0 issues.
- [ ] **Step 4: Commit** `git add -A fms-web fms-mobile && git commit -m "remove dispatch and integration screens"`.

### Task 3: Save the source rule documents

**Files:**
- Create: `docs/domain/food-factory-formulas-and-process-rules.md`, `docs/domain/project-kickoff-prompt.md`

**Interfaces:**
- Produces: the authoritative rule text that Plan 2 and later plans cite.

- [ ] **Step 1: Write both files** with the user's two pasted documents (Formulas & Process Rules; Project Kickoff Prompt) copied verbatim. Add one header line to each: "Source: user, 2026-12-17. Authoritative for rule names, flags and formula shapes."
- [ ] **Step 2: Add the compliance addendum** at the end of the rules file: copy the user's BPOM (CPPOB) / Halal (SJPH) decision (Halal cert gate for ingredients and food-contact packaging, Halal line/zone segregation via allergen changeover engine, BPOM registration + batch code metadata on finished SKUs, audit dossiers from `CalculationTrace` and lot graph; out of scope: portal filings, label approvals, paperwork).
- [ ] **Step 3: Commit** `git add docs/domain && git commit -m "save source rule documents"`.

### Task 4: Engine core types and profile storage

**Files:**
- Create: `engine/core/Flag.java`, `engine/core/Severity.java`, `engine/core/RuleResult.java`, `engine/profile/ProcessProfile.java`, `engine/profile/ProcessProfileRepository.java`, `engine/profile/ProcessProfileService.java`, `engine/profile/ProfileStatus.java` (all under `fms-backend/src/main/java/com/pms/`)
- Create: `db/migration/V32__engine_process_profile.sql`
- Test: `src/test/java/com/pms/engine/profile/ProcessProfileServiceUnitTest.java`, `src/test/java/com/pms/architecture/EngineBoundaryTest.java`

**Interfaces:**
- Consumes: existing approval engine (`com.pms.approval`) and factory scoping (see `com.pms.cost.CostRate` and `FactoryDirectory` for the pattern); follow the entity/repository style of `com.pms.cost.CostRate`.
- Produces:
  - `record Flag(String code, Severity severity)`; `enum Severity { INFO, WARN, BLOCK }`
  - `record RuleResult(Map<String, BigDecimal> metrics, List<Flag> flags, List<String> steps)`
  - `ProcessProfile` entity: `UUID id, UUID factoryId, String ruleCode, UUID itemId (nullable), int version, LocalDate effectiveFrom, ProfileStatus status, Map<String,Object> params (jsonb)`; `enum ProfileStatus { DRAFT, ACTIVE, RETIRED }`
  - `ProcessProfileService.get(UUID id): ProcessProfile` (throws `IllegalStateException` if status≠ACTIVE or `effectiveFrom` > today); `create(...)` makes `version = max+1` for (factory, ruleCode, item); activation goes through the existing approval flow with policy key `PROCESS_PROFILE` (admin approves in slice 1).

- [ ] **Step 1: Write failing tests** in `ProcessProfileServiceUnitTest`: `get_rejectsFutureEffectiveFrom`, `get_rejectsDraftProfile`, `create_incrementsVersionPerRuleAndItem` (two creates → versions 1 and 2; different ruleCode → version 1).
- [ ] **Step 2: Write `EngineBoundaryTest`** (ArchUnit): classes in `com.pms.engine.rules..` and `com.pms.engine.core..` must not depend on `org.springframework..`, `jakarta.persistence..`, or `com.pms.(inventory|wo|cost|qc|procurement|item)..`. Run: expect PASS (empty) now, and it guards later tasks.
- [ ] **Step 3: Run tests**: `./mvnw -q -Dtest=ProcessProfileServiceUnitTest test` → FAIL (types missing).
- [ ] **Step 4: Implement** the types and service. Migration `V32`: table `process_profile(id uuid pk, factory_id uuid not null, rule_code text not null, item_id uuid null, version int not null, effective_from date not null, status text not null, params jsonb not null, created_at timestamptz not null default now(), unique(factory_id, rule_code, coalesce(item_id,'00000000-0000-0000-0000-000000000000'::uuid), version))`; apply the same row-level-security/factory policy used by the latest factory-scoped table (copy the pattern from `V20__costing_foundation.sql`). Register approval policy key `PROCESS_PROFILE` the way `V29` does for `BOM_VERSION`.
- [ ] **Step 5: Run tests** → PASS; run `./mvnw -q test` → all pass.
- [ ] **Step 6: Commit** `git add -A fms-backend && git commit -m "engine core types and process profiles"`.

### Task 5: Immutable CalculationTrace and RuleRunner

**Files:**
- Create: `engine/trace/CalculationTrace.java`, `engine/trace/CalculationTraceRepository.java`, `engine/RuleRunner.java`, `engine/Rule.java`, `db/migration/V33__engine_calculation_trace.sql`
- Test: `src/test/java/com/pms/engine/RuleRunnerUnitTest.java`, `src/test/java/com/pms/engine/trace/CalculationTraceImmutabilityIT.java`

**Interfaces:**
- Consumes: Task 4 (`ProcessProfileService.get`, `RuleResult`, `Flag`).
- Produces:
  - `interface Rule<I> { String code(); RuleResult evaluate(I input, Map<String,Object> params); }` (in `engine/core`, pure)
  - `RuleRunner.run(Rule<I> rule, UUID profileId, I input, Instant deviceTime, TraceContext ctx): CalculationTrace` where `record TraceContext(UUID factoryId, String subjectType, UUID subjectId, BigDecimal costImpact, String costCurrency)`
  - `CalculationTrace` fields: `id, factoryId, ruleCode, profileId, profileVersion, subjectType, subjectId, inputs (jsonb), steps (jsonb), metrics (jsonb), flags (jsonb), costImpact, costCurrency, deviceTime, serverReceivedAt, createdBy`

- [ ] **Step 1: Write failing tests.** `RuleRunnerUnitTest` (fake repository, fake profile service): `run_storesProfileIdAndVersionFromProfile`, `run_storesDeviceTimeAndServerTime`, `run_rejectsRuleCodeNotMatchingProfileRuleCode` (profile for `AQL` used with rule `Q10_DECAY` → `IllegalArgumentException`), `run_propagatesFlagsAndMetricsFromRuleResult`. `CalculationTraceImmutabilityIT` (Testcontainers): insert a trace, then `update` and `delete` via JDBC both throw `DataAccessException`.
- [ ] **Step 2: Run** `./mvnw -q -Dtest=RuleRunnerUnitTest test` → FAIL.
- [ ] **Step 3: Implement** `RuleRunner` (loads profile through `ProcessProfileService.get`, checks code match, calls `rule.evaluate`, saves trace in one transaction). Migration `V33`: table `calculation_trace` with the fields above and indexes on `(factory_id, subject_type, subject_id)` and `(profile_id)`; add a `before update or delete` trigger that raises an exception (append-only); factory RLS same as `V32`.
- [ ] **Step 4: Run** unit tests → PASS. Run the IT if Docker is available; otherwise state it was not run.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "calculation trace and rule runner"`.

### Task 6: Reference rule — threshold pattern (AQL defect %)

**Files:**
- Create: `engine/rules/AqlSamplingRule.java`
- Test: `src/test/java/com/pms/engine/rules/AqlSamplingRuleTest.java`

**Interfaces:**
- Consumes: `Rule<I>`, `RuleResult`, `Flag` (Tasks 4–5).
- Produces: `record AqlInput(int sampleSize, int defectiveUnits)`; `class AqlSamplingRule implements Rule<AqlInput>` with `code() == "AQL_SAMPLING"`. Params keys: `acceptMaxDefectPct` (number), `conditionalMaxDefectPct` (number). Metrics: `defectPct`. Flags: `LOT_ACCEPTED`, `CONDITIONAL_USE_REWORK`, `LOT_REJECTED_RETURN`.

- [ ] **Step 1: Write failing tests** with these cases: (sample 50, defective 1, accept 2.0, conditional 4.0) → `defectPct = 2.00`, flag `LOT_ACCEPTED`; (50, 2) → 4.00 → `CONDITIONAL_USE_REWORK`; (50, 3) → 6.00 → `LOT_REJECTED_RETURN`; (0, 0) → throws `IllegalArgumentException("sampleSize must be > 0")`; (50, 51) → `IllegalArgumentException`; steps list contains the formula text `defect% = defective / sample * 100`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** `evaluate` (scale 2, `RoundingMode.HALF_UP`; thresholds read from params only). **Step 4: Run** → PASS, plus `EngineBoundaryTest` PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "AQL sampling rule"`.

### Task 7: Reference rule — cumulative time-series pattern (Q10 decay)

**Files:**
- Create: `engine/core/TimeSeriesRule.java`, `engine/rules/Q10ShelfLifeRule.java`
- Test: `src/test/java/com/pms/engine/rules/Q10ShelfLifeRuleTest.java`

**Interfaces:**
- Consumes: `Rule<I>`, `RuleResult`, `Flag`.
- Produces: `record TempReading(Instant at, BigDecimal tempC)`; `record Q10Input(BigDecimal remainingHours, List<TempReading> readings)`; `class Q10ShelfLifeRule implements Rule<Q10Input>`, `code() == "Q10_SHELF_LIFE"`. Params: `q10`, `refTempC`, `lowHours`. Metrics: `remainingHours`, `consumedHours`. Flags: `SHELF_LIFE_LOW`, `SHELF_LIFE_EXPIRED`, `THERMAL_EXCURSION_MINOR`.
- Formula (spec): multiplier = `q10 ^ ((T − refTempC) / 10)`; for each interval between consecutive readings, consumed = elapsed hours × multiplier, using the earlier reading's temperature; remaining = start − sum.

- [ ] **Step 1: Write failing tests.** (q10 2, ref 4, remaining 100h; readings 4°C at t0 and 4°C at t0+10h) → consumed 10.00, remaining 90.00, no flags. (14°C for 10h) → multiplier 2 → consumed 20.00, remaining 80.00, flag `THERMAL_EXCURSION_MINOR`. (remaining 5h start, 4°C for 10h) → remaining ≤ 0 → `SHELF_LIFE_EXPIRED`. (remaining 12h after, `lowHours` 24) → `SHELF_LIFE_LOW`. Readings out of time order → `IllegalArgumentException`. Fewer than 2 readings → consumed 0, no flags.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** with `TimeSeriesRule` as a marker sub-interface documenting the fold-over-readings pattern; math in `BigDecimal` with `Math.pow` only for the multiplier then scale 2. **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "Q10 shelf-life rule"`.

### Task 8: Reference rule — graph/sequence pattern (changeover matrix)

**Files:**
- Create: `engine/rules/ChangeoverRule.java`
- Test: `src/test/java/com/pms/engine/rules/ChangeoverRuleTest.java`

**Interfaces:**
- Consumes: `Rule<I>`, `RuleResult`, `Flag`.
- Produces: `record ChangeoverInput(Set<String> previousTags, Set<String> nextTags, boolean wetCleanDone)`; `class ChangeoverRule implements Rule<ChangeoverInput>`, `code() == "CHANGEOVER"`. Params: `incompatible` = list of `[prevTag, nextTag]` pairs, `wetCleanRequiredTags` = list of tags. Flags: `SEQUENCE_OPTIMAL`, `WET_CLEAN_REQUIRED`, `ALLERGEN_CHANGEOVER_BLOCK`. (Tags are generic: allergens now, `NON_HALAL` / `HALAL` in a later plan.)

- [ ] **Step 1: Write failing tests.** (prev {PEANUT}, next {WHEAT}, params incompatible [[PEANUT,WHEAT]], wet clean not done) → `ALLERGEN_CHANGEOVER_BLOCK`; same with `wetCleanDone=true` and PEANUT in `wetCleanRequiredTags` → `SEQUENCE_OPTIMAL`; (prev {PEANUT}, next {WHEAT}), no incompatible pair but PEANUT in wetCleanRequiredTags and not done → `WET_CLEAN_REQUIRED`; (prev {}, next {SOY}) → `SEQUENCE_OPTIMAL`; null input sets → `IllegalArgumentException`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** (block wins over wet-clean flag; a done wet clean clears wet-clean but not a hard incompatible pair). **Step 4: Run** → PASS; run `./mvnw -q test` for the whole backend.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "changeover rule"`.

### Task 9: Wire engine into the app and prove end to end

**Files:**
- Create: `engine/EngineController.java` (POST `/api/v1/engine/run/aql`), `engine/EngineDtos.java`
- Test: `src/test/java/com/pms/engine/EngineApiIT.java`
- Modify: permission seed — new migration `V34__engine_permissions.sql` adding `ENGINE_RUN` and `PROFILE_MANAGE`, granted to the admin role as `V2` grants others.

**Interfaces:**
- Consumes: `RuleRunner.run`, `AqlSamplingRule`, `AqlInput`.
- Produces: `POST /api/v1/engine/run/aql` body `{profileId, sampleSize, defectiveUnits, deviceTime}` → `200 {traceId, metrics, flags}`; requires permission `ENGINE_RUN`; follows the API standards already in repo (`ApiError`, idempotency header per `platform/idempotency` — mirror `AdjustmentController`).

- [ ] **Step 1: Write failing IT** `EngineApiIT` (Testcontainers + existing test support): create and activate an `AQL_SAMPLING` profile, POST sample 50 / defective 3 → response flags contain `LOT_REJECTED_RETURN` and a `calculation_trace` row exists; a user without `ENGINE_RUN` gets 403; sampleSize 0 gets 400 with `fieldErrors`.
- [ ] **Step 2: Run** → FAIL (needs Docker; if unavailable state so and rely on unit tests plus compile). **Step 3: Implement** controller, DTOs, migration `V34`. **Step 4: Run** → PASS.
- [ ] **Step 5: Final verify.** `./mvnw -q test` all pass; `./mvnw -q -DskipTests compile` clean; `EngineBoundaryTest` and `NoDispatchOrIntegrationTest` pass. 
- [ ] **Step 6: Commit** `git add -A fms-backend && git commit -m "engine API and permissions"`.

---

## Self-Review Notes

- Spec coverage: cleanup (T1–T2), source docs (T3), engine core / profiles / trace (T4–T5), three patterns (T6–T8), end-to-end proof (T9). Compliance rules, Slice 1 and later families are deliberately in later plans.
- Type check: `Rule<I>`, `RuleResult`, `Flag`, `ProcessProfileService.get`, `RuleRunner.run`, `TraceContext` are named the same in every task that uses them.
