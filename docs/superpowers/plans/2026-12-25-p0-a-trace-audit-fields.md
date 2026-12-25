# P0-A: Calculation Trace Audit and Cost Fields

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every calculation trace records who ran it, and a net weight check records what the giveaway cost.

**Architecture:** `RuleRunner` reads the current `AuditablePrincipal` for `created_by`. A new `run` overload takes a cost function, applied to the rule result before the insert, because `engine.calculation_trace` is append-only.

**Tech Stack:** Java, Spring Boot, JDBC, JUnit 5, Testcontainers.

**Spec:** `about_project.md` §5.1.

## Order and collisions

- Task 1 can start now. It touches only `engine/RuleRunner.java` and its test.
- Task 2 starts **after `packaging-p4` is merged**: P4 changes `packing/PackCheckService.java`.
- No migration. `cost_impact`, `cost_currency` and `created_by` exist since V33.

## Global Constraints

- `com.sbn.engine.core` and `com.sbn.engine.rules` keep zero Spring or module imports (`EngineBoundaryTest`).
- `TraceContext` keeps its five components; other call sites stay as they are.
- A run with no signed-in user (scheduled job) stores `created_by` null and does not fail.
- Currency is IDR only.

## Review Focus

- No effective standard cost: the check saves, cost fields stay null.
- Zero giveaway: cost is `0`, not null.
- Standard cost in another base unit than KG: convert, do not multiply kg by a per-pack price.
- `unitsInLot` absent: no `giveawayKg`, so no cost.
- Cost lookup throws: the food-safety check must still save.

---

### Task 1: `createdBy`

**Files:**
- Modify: `fms-backend/src/main/java/com/sbn/engine/RuleRunner.java`
- Test: `fms-backend/src/test/java/com/sbn/engine/RuleRunnerUnitTest.java`

**Interfaces:**
- Produces: `trace.getCreatedBy()` = `AuditablePrincipal.auditId()` of the current authentication, else null.

- [ ] **Step 1:** Write `stampsTheSignedInStaffAsCreator` (put an `AuditablePrincipal` with a known UUID in `SecurityContextHolder`, assert `createdBy` equals it) and `leavesCreatorNullWithoutAUser` (cleared context, assert null). Clear the context after each test.
- [ ] **Step 2:** `./mvnw test -Dtest=RuleRunnerUnitTest` → first test FAILS with null.
- [ ] **Step 3:** In `run`, `t.setCreatedBy(currentActor())`; private `static UUID currentActor()` reads the principal and returns null when there is none.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5:** `git commit -m "engine: record who ran each calculation"`

### Task 2: Giveaway cost on `NET_WEIGHT`

**Files:**
- Modify: `engine/RuleRunner.java`, `packing/PackCheckService.java`
- Create: `engine/CostImpact.java`, `packing/GiveawayCost.java`
- Test: `engine/RuleRunnerUnitTest.java`, `packing/GiveawayCostUnitTest.java`, `packing/PackCheckServiceUnitTest.java`

**Interfaces:**
- Produces: `record CostImpact(BigDecimal amount, String currency)`
- Produces: `<I> CalculationTrace run(Rule<I>, UUID profileId, I input, Instant deviceTime, TraceContext ctx, Function<RuleResult, Optional<CostImpact>> cost)`. The existing five-argument `run` delegates with `r -> Optional.empty()`.
- Produces: `Optional<CostImpact> GiveawayCost.of(UUID factoryId, UUID itemId, BigDecimal labelWeightG, RuleResult result, LocalDate asOf)`
- Consumes: `StandardCostQuery.effectiveStandard(itemId, factoryId, asOf)`, `ItemQuery`, the UoM conversion service used by `UomMassConverter`.

**Calculation:** `amount = giveawayKg × costPerKg`, scale 4, HALF_UP. `costPerKg = totalPerBaseUom / kgPerBaseUom`. `kgPerBaseUom` is the item's base UoM converted to KG; when no conversion exists (a count unit), use `labelWeightG / 1000`.

- [ ] **Step 1:** Failing tests in `GiveawayCostUnitTest`: `kgItemMultipliesDirectly` (2.000 kg × 10000/kg = 20000.0000 IDR), `packItemDividesByLabelWeight` (label 250 g, 2500 per pack, 2 kg = 20000.0000), `noStandardIsEmpty`, `noGiveawayKgMetricIsEmpty`, `zeroGiveawayIsZero`. In `RuleRunnerUnitTest`: `storesTheCostFromTheResult` and `aFailingCostFunctionStillStoresTheTrace` (function throws; assert trace inserted, cost null).
- [ ] **Step 2:** `./mvnw test -Dtest=GiveawayCostUnitTest,RuleRunnerUnitTest` → compilation failure.
- [ ] **Step 3:** Implement. `run` catches `RuntimeException` from the cost function and logs a warning. `PackCheckService` passes `GiveawayCost` for `NET_WEIGHT` only.
- [ ] **Step 4:** `./mvnw test -Dtest=GiveawayCostUnitTest,RuleRunnerUnitTest,PackCheckServiceUnitTest,StandaloneArchitectureTest` → PASS. If the architecture test forbids `packing` → `cost`, move the lookup behind a new port in `platform/cost`, implemented in `cost`.
- [ ] **Step 5:** `git commit -m "packing: record giveaway cost on net weight checks"`

## Closing check

- [ ] `./mvnw clean test` → BUILD SUCCESS.
- [ ] Tick the `CalculationTrace` line in `about_project.md` §5.1.
