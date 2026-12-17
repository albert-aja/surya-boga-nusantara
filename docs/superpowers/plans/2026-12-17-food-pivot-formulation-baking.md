# Food Pivot Formulation and Baking Implementation Plan (Baker's % + moisture curve)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** For a work order, compute a Baker's-percentage batch plan against mixer capacity and hydration limits, and record weight readings during a bake/dry step so the engine reports the moisture-loss curve, target-reached, over-drying and case-hardening flags, each with a `CalculationTrace`.

**Architecture:** Two new pure rules in the engine (`BAKERS_PERCENT`, `MOISTURE_CURVE`). The work-order module (`com.pms.wo`) gets two small tables, a weight-reading service and a batch-plan service that call `RuleRunner`. Rules stay pure; the BOM and routing modules are untouched (no new columns). Advisory only: flags are reported and stored, nothing blocks the work order in this plan.

**Tech Stack:** Java 21, Spring Boot, Postgres 16 + Flyway, JUnit 5. `*IT` need Docker; if Docker is off they are compile-only and must be reported as not run.

**Spec:** `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md`. **Source rules:** `docs/domain/food-factory-formulas-and-process-rules.md` (sections 2 and 4). **Earlier plans:** foundation and intake (built, branch `food-pivot-intake`).

**Plan series:** plan 3 of N. Later: packing + BPOM; cold-chain FEFO + trace graph; Halal segregation + dossiers; thermal/ferment/frying rules; loss cost; web and mobile screens.

## Global Constraints

- Migrations append-only; next file is `V39__wo_process_readings.sql`.
- Engine `core` and `rules` packages stay pure (no Spring, JPA/JDBC, other-module imports): `EngineBoundaryTest`.
- All thresholds come from `ProcessProfile` params (rule codes `BAKERS_PERCENT`, `MOISTURE_CURVE`); item-specific profile (the work-order item) wins over factory-wide (`ProcessProfileService.getFor(factoryId, ruleCode, itemId, date)`).
- Runs go through `RuleRunner.run(Rule<I>, UUID profileId, I input, Instant deviceTime, TraceContext ctx)`; `TraceContext(UUID factoryId, String subjectType, UUID subjectId, BigDecimal costImpact, String costCurrency)`.
- Only `com.pms.wo` may mention `wo.*` tables (`WorkOrderOwnershipTest`: add the new table names). `com.pms.wo` may use from bom/routing/inventory/item only the classes listed in `StandaloneArchitectureTest.workOrdersUseOnlyPublicApis`; it may use `com.pms.engine` freely.
- Flag names: `MIXER_OVER_CAPACITY`, `HYDRATION_OUT_OF_SPEC`, `TARGET_DRYNESS_HIT`, `OVER_DRYING_YIELD_LOSS`, `CASE_HARDENING_RISK`.
- Mass is handled in kilograms; ingredient quantities in other units are converted with `UomService` or the request fails with a clear 422.
- WO write permission is `WO_EXECUTE`, read is `WO_VIEW`; both checked with factory scope of the work order.

## Review Focus

- Base (flour) requirement missing, zero, or in a unit that cannot convert to kg (expect: 422 with the item named, no NPE, no divide by zero).
- Hydration item not among the work order's requirements (expect: 422, not a silent skip).
- Weight readings out of time order, equal timestamps, or weight rising above the first reading (expect: reading rejected with a clear message; first reading defines the initial weight).
- Moisture check with only one reading (expect: lossPct 0, no flags other than none, no rate).
- Reading or check on a work order that is not IN_PROGRESS, or on an operation seq that does not exist (expect: 409 / 404).
- Two ACTIVE profiles for the same rule (expect: item-specific wins).

---

## File Structure

- Create (engine rules): `engine/rules/BakersLine.java`, `BakersInput.java`, `BakersPercentRule.java`, `WeightPoint.java`, `MoistureInput.java`, `MoistureCurveRule.java`.
- Modify: `engine/profile/ProfileParamValidator.java`, `src/test/java/com/pms/architecture/WorkOrderOwnershipTest.java`, `docs/domain/seed-profiles.md`.
- Create (wo): `wo/StepReadingStore.java`, `wo/JdbcStepReadingStore.java`, `wo/StepReadingService.java`, `wo/StepReadingController.java`, `wo/StepReadingDtos.java`, `wo/BatchPlanService.java`, `wo/BatchPlanController.java`, `wo/BatchPlanDtos.java`.
- Migration: `V39__wo_process_readings.sql`.
- All Java under `fms-backend/src/main/java/com/pms/`; tests mirror the package under `src/test/java/com/pms/`.

---

### Task 1: Baker's percentage rule (pure)

**Files:**
- Create: `engine/rules/BakersLine.java`, `BakersInput.java`, `BakersPercentRule.java`
- Test: `src/test/java/com/pms/engine/rules/BakersPercentRuleTest.java`

**Interfaces:**
- Consumes: `Rule<I>`, `RuleResult`, `Flag`, `Severity`, `RuleParams`.
- Produces: `record BakersLine(String key, BigDecimal percent)`; `record BakersInput(BigDecimal baseMassKg, List<BakersLine> lines, String hydrationKey)` (`hydrationKey` may be null; the base ingredient is 100% and is not in `lines`); `BakersPercentRule implements Rule<BakersInput>`, `code() == "BAKERS_PERCENT"`. Params: `mixerMaxKg` (number, > 0), `hydrationMinPct`, `hydrationMaxPct` (numbers, required only when `hydrationKey` is given). Metrics: `totalMassKg`, `batchesNeeded` (integer, `ceil(totalMassKg / mixerMaxKg)`), `mass:<key>` per line (kg, scale 3), `hydrationPct` (when `hydrationKey` given). Flags: `MIXER_OVER_CAPACITY` (BLOCK, when `totalMassKg > mixerMaxKg`), `HYDRATION_OUT_OF_SPEC` (WARN, when hydration percent is outside the inclusive range). Formula: line mass = `baseMassKg * percent / 100`; total = base + sum of lines.

- [ ] **Step 1: Write failing tests**: base 10 kg, lines water 65, salt 2, yeast 1, `mixerMaxKg` 20 → total 16.800, `mass:water` 6.500, `batchesNeeded` 1, no flags with hydration range 60–70; same with `mixerMaxKg` 15 → `MIXER_OVER_CAPACITY` and `batchesNeeded` 2; hydration 75 with range 60–70 → `HYDRATION_OUT_OF_SPEC`; hydration exactly 70 → no flag; `hydrationKey` "water" absent from lines → `IllegalArgumentException` naming the key; base mass ≤ 0, null base, null lines, negative percent, duplicate keys → `IllegalArgumentException`; `mixerMaxKg` 0 or missing → `IllegalArgumentException` naming `mixerMaxKg`; `hydrationKey` given but range params missing → `IllegalArgumentException`; `hydrationMinPct > hydrationMaxPct` → `IllegalArgumentException`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=BakersPercentRuleTest` in `fms-backend` → FAIL (classes missing).
- [ ] **Step 3: Implement** with `BigDecimal` only; steps list shows the formula and the numbers.
- [ ] **Step 4: Run** the test plus `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "Baker's percentage rule"`.

### Task 2: Moisture curve rule (pure, time series)

**Files:**
- Create: `engine/rules/WeightPoint.java`, `MoistureInput.java`, `MoistureCurveRule.java`
- Test: `src/test/java/com/pms/engine/rules/MoistureCurveRuleTest.java`

**Interfaces:**
- Consumes: `TimeSeriesRule<I>`, `RuleResult`, `Flag`, `Severity`, `RuleParams`.
- Produces: `record WeightPoint(Instant at, BigDecimal weightKg)`; `record MoistureInput(List<WeightPoint> points)`; `MoistureCurveRule implements TimeSeriesRule<MoistureInput>`, `code() == "MOISTURE_CURVE"`. Params: `targetLossPct`, `overDryMarginPct`, `maxRatePctPerHour` (numbers > 0). Metrics: `lossPct` (`(W0 - Wlast) / W0 * 100`, scale 2), `ratePctPerHour` (loss % per hour over the last interval, scale 2; absent with fewer than 2 points or zero elapsed time), `projectedMinutesToTarget` (linear, last interval rate; present only when target not yet reached and rate > 0, scale 0). Flags: `TARGET_DRYNESS_HIT` (INFO) when `targetLossPct <= lossPct <= targetLossPct + overDryMarginPct`; `OVER_DRYING_YIELD_LOSS` (WARN) when `lossPct > targetLossPct + overDryMarginPct`; `CASE_HARDENING_RISK` (WARN) when `ratePctPerHour > maxRatePctPerHour`.

- [ ] **Step 1: Write failing tests**: points 10.000 kg at t0, 9.000 kg at t0+2h, target 12, margin 3, maxRate 8 → loss 10.00, rate 5.00, projected minutes `ceil`-free exact: (12-10)/5*60 = 24, no flags; weight 8.800 at +2h → loss 12.00 → `TARGET_DRYNESS_HIT`, no projection; 8.500 → 15.00 → `TARGET_DRYNESS_HIT` (edge: equals target+margin); 8.400 → 16.00 → `OVER_DRYING_YIELD_LOSS`; fast interval (10.000 → 9.000 in 30 minutes = 20 %/h) with maxRate 8 → `CASE_HARDENING_RISK`; single point → loss 0.00, no rate, no flags; weight equal to first → loss 0.00, rate 0.00, no projection; empty list, null, weight ≤ 0, points out of order, equal timestamps in the last pair → `IllegalArgumentException`; a weight above the first point's weight → `IllegalArgumentException("weight must not rise above the first reading")`; missing or non-positive param → `IllegalArgumentException` naming it.
- [ ] **Step 2: Run** `./mvnw test -Dtest=MoistureCurveRuleTest` → FAIL.
- [ ] **Step 3: Implement** (`BigDecimal`, `RoundingMode.HALF_UP`, minutes via `Duration.between(...).toSeconds()`).
- [ ] **Step 4: Run** the test plus `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "moisture curve rule"`.

### Task 3: Profile parameter validation for the new rules

**Files:**
- Modify: `engine/profile/ProfileParamValidator.java`
- Test: extend `src/test/java/com/pms/engine/profile/ProfileParamValidatorTest.java`

**Interfaces:**
- Consumes: Task 1 and 2 param names.
- Produces: `ProfileParamValidator.validate` accepts rule codes `BAKERS_PERCENT` (numbers: `mixerMaxKg`; optional `hydrationMinPct`, `hydrationMaxPct` must be numbers when present) and `MOISTURE_CURVE` (numbers: `targetLossPct`, `overDryMarginPct`, `maxRatePctPerHour`).

- [ ] **Step 1: Write failing tests**: valid params pass for both codes; missing `mixerMaxKg` names the key; `hydrationMinPct` as a string is rejected; missing `maxRatePctPerHour` names the key.
- [ ] **Step 2: Run** `./mvnw test -Dtest=ProfileParamValidatorTest` → FAIL. **Step 3: Implement** (extend the number map; add an `OPTIONAL_NUMBERS` map). **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "validate baking profile params"`.

### Task 4: Work-order reading tables

**Files:**
- Create: `db/migration/V39__wo_process_readings.sql`
- Modify: `src/test/java/com/pms/architecture/WorkOrderOwnershipTest.java` (add `wo_weight_reading|wo_step_check` to the regex)

**Interfaces:**
- Produces: `wo.wo_weight_reading(id uuid pk, wo_id uuid not null references wo.work_order(id), operation_seq int not null, measured_at timestamptz not null, weight_kg numeric(14,4) not null check (weight_kg > 0), recorded_by uuid, created_at timestamptz default now())` with unique `(wo_id, operation_seq, measured_at)`; `wo.wo_step_check(id uuid pk, wo_id uuid not null references wo.work_order(id), operation_seq int not null, rule_code text not null, trace_id uuid not null references engine.calculation_trace(id), flag_codes text not null, created_at timestamptz default now())`. Both append-only: `before update or delete` trigger raising an exception (same shape as `engine.forbid_trace_mutation`, own function `wo.forbid_reading_mutation`).

- [ ] **Step 1: Write the migration.** **Step 2: Update the ownership regex**; run `./mvnw test -Dtest=WorkOrderOwnershipTest,MigrationFilesTest` → PASS (contiguity and ownership).
- [ ] **Step 3: Commit** `git add -A fms-backend && git commit -m "work order reading tables"`.

### Task 5: Weight readings and moisture check

**Files:**
- Create: `wo/StepReadingStore.java`, `JdbcStepReadingStore.java`, `StepReadingService.java`, `StepReadingController.java`, `StepReadingDtos.java`, `wo/WorkOrderLookup.java`, `wo/JdbcWorkOrderLookup.java`
- Test: `src/test/java/com/pms/wo/StepReadingServiceUnitTest.java`, `src/test/java/com/pms/wo/StepReadingApiIT.java`

**Interfaces:**
- Consumes: Task 2 rule, Task 3 validator, Task 4 tables, `RuleRunner`, `ProcessProfileService.getFor`, `ScopeGuard`, `IdempotencyService`.
- Produces:
  - Ports: `record WorkOrderRef(UUID id, UUID factoryId, UUID itemId, String status, Set<Integer> operationSeqs)`; `interface WorkOrderLookup { Optional<WorkOrderRef> find(UUID woId); }`; `interface StepReadingStore { void insertWeight(UUID woId, int seq, Instant at, BigDecimal kg, UUID by); List<WeightRow> weights(UUID woId, int seq); void insertCheck(StepCheck c); List<StepCheck> checks(UUID woId, int seq); }` with `record WeightRow(Instant at, BigDecimal kg)` and `record StepCheck(UUID id, UUID woId, int seq, String ruleCode, UUID traceId, String flagCodes)`.
  - `StepReadingService`: `WeightRow addWeight(UUID woId, int seq, BigDecimal kg, Instant at, UUID by)` (work order must be `IN_PROGRESS` else `ConflictException`; unknown work order or seq → `NotFoundException`; `at` must be after the latest stored reading for this seq else `BusinessRuleException("READING_OUT_OF_ORDER")`; weight must not exceed the first stored weight else `BusinessRuleException("WEIGHT_RISES")`); `StepCheck runMoistureCheck(UUID woId, int seq, Instant deviceTime)` (needs at least one reading else `BusinessRuleException("NO_READINGS")`; profile via `getFor(factoryId, "MOISTURE_CURVE", itemId, today UTC)` missing → `BusinessRuleException("PROFILE_MISSING")`; rule input error → `BusinessRuleException("RULE_INPUT_INVALID")`; trace subject `("WO_OPERATION", woId)`; result flags stored as comma-separated codes).
  - Endpoints (all under `/api/v1/work-orders/{id}/operations/{seq}`): `POST /weights` body `{weightKg, measuredAt}` (`WO_EXECUTE`, `Idempotency-Key` required), `POST /moisture-check` body `{deviceTime}` (`WO_EXECUTE`), `GET /checks` (`WO_VIEW`). Each endpoint checks `scope.can(permission, factoryId)` and answers 404 when out of scope.

- [ ] **Step 1: Write failing tests** (`StepReadingServiceUnitTest` with in-memory store, fake lookup, `InMemoryProfileRepository`, in-memory trace list): first reading accepted; second later reading accepted; earlier or equal timestamp → `READING_OUT_OF_ORDER`; heavier than first → `WEIGHT_RISES`; WO `RELEASED` → `ConflictException`; unknown seq → `NotFoundException`; moisture check with readings 10.0 kg then 8.8 kg two hours later and profile (`targetLossPct` 12, `overDryMarginPct` 3, `maxRatePctPerHour` 8) stores a check with `TARGET_DRYNESS_HIT` and one trace of subject type `WO_OPERATION`; one reading → check stored with no flags; no readings → `NO_READINGS`; no profile → `PROFILE_MISSING`. `StepReadingApiIT` (Docker): 403 without `WO_EXECUTE`, 404 for another factory's work order, 400 for `weightKg` 0.
- [ ] **Step 2: Run** `./mvnw test -Dtest=StepReadingServiceUnitTest` → FAIL.
- [ ] **Step 3: Implement** ports, JDBC adapters (read `wo.work_order` and `wo.wo_operation` in `JdbcWorkOrderLookup`), service, controller, DTOs (bean validation: `@DecimalMin("0.0001")` weight, `@NotNull` times).
- [ ] **Step 4: Run** unit tests, `WorkOrderOwnershipTest`, `StandaloneArchitectureTest` and the full non-Docker suite `./mvnw test "-Dtest=!*IT,!SsccTest"` → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "weight readings and moisture check"`.

### Task 6: Batch plan for a work order

**Files:**
- Create: `wo/BatchPlanService.java`, `BatchPlanController.java`, `BatchPlanDtos.java`, `wo/RequirementLookup.java`, `wo/JdbcRequirementLookup.java`
- Test: `src/test/java/com/pms/wo/BatchPlanServiceUnitTest.java`, `src/test/java/com/pms/wo/BatchPlanApiIT.java`

**Interfaces:**
- Consumes: Task 1 rule, Task 3 validator, `WorkOrderLookup` (Task 5), `UomService` (convert to `KG`), `RuleRunner`, `ProcessProfileService.getFor`.
- Produces: `record Requirement(UUID itemId, String itemCode, BigDecimal qty, String uom)`; `interface RequirementLookup { List<Requirement> forWorkOrder(UUID woId); }` (reads `wo.wo_material_requirement`, `component_item_id`, `component_code`, `required_qty`, `uom`). `BatchPlanService.plan(UUID woId, UUID baseItemId, UUID hydrationItemId, Instant deviceTime)` returns `BatchPlan(UUID traceId, BigDecimal totalMassKg, int batchesNeeded, List<PlanLine> lines, List<String> flagCodes)` with `record PlanLine(UUID itemId, String itemCode, BigDecimal massKg, BigDecimal percent)`. Steps: load requirements; convert each to kg through a `MassConverter` functional port `BigDecimal toKg(UUID itemId, BigDecimal qty, String uom)` (implemented with `UomService.convert`, failure → `BusinessRuleException("NOT_A_MASS_UNIT")` naming the item); base line must exist and be > 0 else `BusinessRuleException("BASE_ITEM_MISSING")`; percent of each other line = line kg / base kg * 100 (scale 4); hydration item must be among the lines else `BusinessRuleException("HYDRATION_ITEM_MISSING")`; run `BakersPercentRule` with `baseMassKg` = base kg, profile `getFor(factoryId, "BAKERS_PERCENT", woItemId, today UTC)` (missing → `PROFILE_MISSING`); trace subject `("WORK_ORDER", woId)`. Endpoint `POST /api/v1/work-orders/{id}/batch-plan` body `{baseItemId, hydrationItemId, deviceTime}` (`WO_VIEW`, factory scope, 404 out of scope). Work order status must be at least `RELEASED` (requirements exist only after release) else `ConflictException`.

- [ ] **Step 1: Write failing tests** with fake lookups: base flour 10 kg, water 6.5 kg, salt 0.2 kg, yeast 0.1 kg, profile `mixerMaxKg` 20, hydration 60–70 → total 16.800, percents 65 / 2 / 1, `batchesNeeded` 1, no flags, one trace; `mixerMaxKg` 15 → `MIXER_OVER_CAPACITY`; water 7.5 kg → `HYDRATION_OUT_OF_SPEC`; base item absent or 0 → `BASE_ITEM_MISSING`; hydration item absent → `HYDRATION_ITEM_MISSING`; a requirement in `PCS` for an item without a mass conversion → `NOT_A_MASS_UNIT`; work order in `DRAFT` → `ConflictException`; no profile → `PROFILE_MISSING`; a requirement in grams converts (`GRAM` 500 → 0.5 kg through the converter fake). `BatchPlanApiIT` (Docker): 403 without `WO_VIEW`, 404 for another factory's work order.
- [ ] **Step 2: Run** `./mvnw test -Dtest=BatchPlanServiceUnitTest` → FAIL. **Step 3: Implement.** Read `UomService`'s public signature (`convert(...)` used in `WorkOrderService` release) and adapt `MassConverter` to it.
- [ ] **Step 4: Run** the unit tests, architecture tests and the full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "batch plan with Baker's percentage"`.

### Task 7: Seed doc and verification

**Files:**
- Modify: `docs/domain/seed-profiles.md`

**Interfaces:** documents example params `BAKERS_PERCENT` `{"mixerMaxKg": 20, "hydrationMinPct": 60, "hydrationMaxPct": 70}` and `MOISTURE_CURVE` `{"targetLossPct": 12, "overDryMarginPct": 3, "maxRatePctPerHour": 8}`, marked as example values.

- [ ] **Step 1: Add the two rows** and one note: readings are advisory and do not block a work order.
- [ ] **Step 2: Final verification**: `./mvnw test "-Dtest=!*IT,!SsccTest"` → all pass; `./mvnw -q test-compile` → no errors; if Docker is available run `./mvnw test -Dtest=StepReadingApiIT,BatchPlanApiIT` → pass, otherwise record "not run".
- [ ] **Step 3: Commit** `git add -A docs fms-backend && git commit -m "seed profile examples for baking"`.

---

## Self-Review Notes

- Spec coverage: Baker's percentage and dynamic batch scaling against mixer capacity (T1, T6), hydration check (T1, T6), drying/baking moisture curve with target, over-drying and case-hardening flags (T2, T5), versioned profiles and traces (T3, all runs). Brine, seasoning ratio, thermal, ferment, frying: later plans. Blocking WO completion on flags and loss cost: later plans.
- Type check: `BakersInput`, `BakersLine`, `MoistureInput`, `WeightPoint`, `WorkOrderLookup`/`WorkOrderRef`, `StepReadingStore`/`StepCheck`, `RequirementLookup`/`Requirement`, `MassConverter` are used with the same names in every task.
- Known gaps carried: no per-operation start/complete exists in `com.pms.wo`, so readings attach to an operation by `seq` while the work order is IN_PROGRESS; operation kinds are not modelled (routing `workstation_type` is free text).
