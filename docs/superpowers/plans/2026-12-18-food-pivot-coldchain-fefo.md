# Food Pivot Cold-Chain and FEFO Implementation Plan (lot-factory binding, shelf-life decay, FEFO ranking)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** (1) Close the open plan-4 gap: a lot's factory is derived from where it actually holds stock, so pack checks, QA release and the release blocker can no longer be driven by a claimed factory. (2) Add a `coldchain` module: warehouse temperature readings, a Q10 thermal-decay assessment of a lot's remaining shelf life, and a FEFO ranking of lots by effective remaining life.

**Architecture:** `inventory` gains two small public queries (`LotQuery.factoriesHolding`, a new `StockLotQuery`). `packing` uses them. A new `coldchain` module (schema `cold`) owns readings and the ranking; it reuses the existing pure `Q10ShelfLifeRule` and `RuleRunner`. The FEFO ranking is a read-only computation (no trace per lot per call); an explicit assessment endpoint writes a `CalculationTrace`.

**Tech Stack:** Java 21, Spring Boot, Postgres 16 + Flyway, JUnit 5. `*IT` need Docker; if Docker is off they are compile-only and must be reported as not run.

**Spec:** `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md` (Slice 1 warehouse/FEFO, Engine design). **Source rules:** `docs/domain/food-factory-formulas-and-process-rules.md` (section 6). **Earlier plans:** foundation, intake, baking, packing (merged to `main`).

**Plan series:** plan 5 of N. Later: full trace graph with recall propagation; Halal line segregation and dossiers; packaging crafting; thermal/ferment/frying rules; loss cost; web and mobile screens.

## Global Constraints

- Migration append-only: next file is `V42__coldchain_readings.sql`.
- Engine `core`/`rules` stay pure (`EngineBoundaryTest`); no rule code changes in this plan. Thresholds come from `ProcessProfile` params (`Q10_SHELF_LIFE`: `q10`, `refTempC`, `lowHours`; new optional `staleAfterMinutes`).
- Only `com.pms.inventory` mentions `inv.*` tables (`InventoryOwnershipTest`); only `com.pms.coldchain` mentions `cold.*` tables (add `ColdChainOwnershipTest`). `coldchain` may depend only on `com.pms.inventory` public queries (`StockLotQuery`, `LotQuery`), `com.pms.engine`, and `com.pms.platform`; not on org, iam, procurement, wo, qc, packing.
- A warehouse is the temperature zone (org has no storage class): readings belong to a warehouse. Unknown temperature before the first reading is treated as the profile's `refTempC`.
- Reading permission `COLD_RECORD`, view permission `COLD_VIEW` (new, seeded in V42 to `SUPER_ADMIN` and `FACTORY_MANAGER`; `VIEWER` gets `COLD_VIEW`). Scope checks use `ScopeGuard.canWarehouse(permission, factoryId, warehouseId)`.
- Temperatures in °C, valid range -80 to 60 inclusive; times are `Instant`.
- Flag names reused: `SHELF_LIFE_LOW`, `SHELF_LIFE_EXPIRED`, `THERMAL_EXCURSION_MINOR`, `TELEMETRY_STALE`.

## Review Focus

- A lot that is held in factory A is claimed as factory B on a pack check or QA release (expect: 404, never a check or release).
- A lot held in two factories (expect: a check or release by either holder is allowed; the release blocker requires the checks that apply in every holding factory).
- QC pass or NCR release of a QUARANTINE flagged lot with no pack check when an item-specific `NET_WEIGHT`/`MAP_GAS` profile is active in a holding factory (expect: refused by the blocker, any route).
- Lot with no expiry date, a lot with expiry already passed, no readings at all, readings older than the lot's first stock-in, duplicate reading timestamp, temperature out of range (expect: defined result or coded 4xx, never NPE or 500).
- FEFO ranking must not list QUARANTINE, REJECTED or EXPIRED lots, lots with zero available stock, or lots of another warehouse; ties on remaining hours break by lot number.
- Stale telemetry (latest reading older than `staleAfterMinutes`) must be flagged, not silently ignored.

---

## File Structure

- Modify (inventory): `inventory/LotQuery.java`, `inventory/LotQueryService.java`; create `inventory/StockLotQuery.java`, `inventory/StockLotQueryService.java`.
- Modify (packing): `packing/LotRef.java`, `LotQueryLookup.java`, `PackCheckService.java`, `QaReleaseService.java`, `PackCheckReleaseBlocker.java`, existing packing unit tests.
- Create (coldchain): `coldchain/ZoneReading.java`, `ReadingStore.java`, `JdbcReadingStore.java`, `ReadingService.java`, `ThermalHistory.java`, `LotShelfLifeService.java`, `FefoRanker.java`, `ColdChainController.java`, `ColdChainDtos.java`.
- Modify: `engine/profile/ProfileParamValidator.java` (optional `staleAfterMinutes`), `docs/domain/seed-profiles.md`, `src/test/java/com/pms/architecture/StandaloneArchitectureTest.java`.
- Migration: `V42__coldchain_readings.sql`. Java under `fms-backend/src/main/java/com/pms/`; tests mirror packages.

---

### Task 1: Which factories hold a lot (inventory query)

**Files:**
- Modify: `inventory/LotQuery.java`, `inventory/LotQueryService.java`
- Test: `src/test/java/com/pms/inventory/LotQueryFactoriesIT.java` (Docker, compile-only if Docker off)

**Interfaces:**
- Produces: `Set<UUID> LotQuery.factoriesHolding(UUID lotId)`: factory ids with `qty_on_hand > 0` of that lot in `inv.stock_balance`; empty for an unknown lot or a lot with no stock. `LotQuery` stays a single-method-per-purpose interface; existing implementers/lambdas in tests that use `LotQuery` as a lambda must be converted (the interface now has two methods).

- [ ] **Step 1: Find every implementer and lambda of `LotQuery`** (`grep -rn "LotQuery" src`) and list them in the ledger.
- [ ] **Step 2: Write the IT** (`LotQueryFactoriesIT`): lot with balance 5 in factory A → `{A}`; with balances in A and B → both; balance 0 in B → only A; unknown lot → empty. Compile only if Docker is off.
- [ ] **Step 3: Implement** in `LotQueryService` with `select distinct factory_id from inv.stock_balance where lot_id = ? and qty_on_hand > 0`; add a `default` method on the interface returning `Set.of()` is NOT allowed (it would hide missing implementations): make it abstract and fix the implementers and test lambdas found in Step 1.
- [ ] **Step 4: Run** `./mvnw -q test-compile` → no errors; full non-Docker suite `./mvnw test "-Dtest=!*IT,!SsccTest"` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "which factories hold a lot"`.

### Task 2: Packing derives the factory from the lot

**Files:**
- Modify: `packing/LotRef.java` (add `Set<UUID> factoryIds`), `LotQueryLookup.java`, `PackCheckService.java`, `QaReleaseService.java`, `PackCheckReleaseBlocker.java`
- Test: update `PackCheckServiceUnitTest`, `QaReleaseServiceUnitTest`, `PackCheckReleaseBlockerUnitTest`

**Interfaces:**
- Consumes: Task 1 `LotQuery.factoriesHolding`, `ProcessProfileService.resolveActive(factoryId, ruleCode, itemId, date)`.
- Produces: `record LotRef(UUID lotId, UUID itemId, String status, Set<UUID> factoryIds)`. `PackCheckService.runNetWeight/runMap` and `QaReleaseService.release` throw `NotFoundException("Lot not found")` when `factoryId` is not in `lot.factoryIds()`. `PackCheckReleaseBlocker(PackCheckStore store, LotLookup lots, ProcessProfileService profiles, Clock clock)` now also refuses release when, for any factory in `lot.factoryIds()`, an **item-specific** (`profile.getItemId() != null`) active `NET_WEIGHT` or `MAP_GAS` profile exists and the lot has no check of that type (reason names the type and says a check is required); a blocking latest check still refuses as before.

- [ ] **Step 1: Write failing tests**: `PackCheckServiceUnitTest` — claimed factory not among `factoryIds` → `NotFoundException` for net weight and MAP, nothing stored; lot held in two factories accepts either. `QaReleaseServiceUnitTest` — claimed factory not holding the lot → `NotFoundException`, releaser not called. `PackCheckReleaseBlockerUnitTest` — item-specific `NET_WEIGHT` profile active in a holding factory and no check → blocked with "check is required"; same with a passing check → no objection; factory-wide profile (no item) and no check → no objection; profile active only in a non-holding factory → no objection; two holding factories, profile in only the second → blocked; blocking latest check still blocks. Update the existing fixtures' `LotRef` constructions with a factory set containing `FACTORY`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=PackCheckServiceUnitTest,QaReleaseServiceUnitTest,PackCheckReleaseBlockerUnitTest` → FAIL.
- [ ] **Step 3: Implement** (adapter fills `factoryIds` from `lots.factoriesHolding(lotId)`).
- [ ] **Step 4: Run** the three tests, `StandaloneArchitectureTest`, `PackingOwnershipTest` and the full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "packing derives factory from lot stock"`.

### Task 3: Temperature readings per warehouse

**Files:**
- Create: `db/migration/V42__coldchain_readings.sql`, `coldchain/ZoneReading.java`, `ReadingStore.java`, `JdbcReadingStore.java`, `ReadingService.java`, `ColdChainController.java`, `ColdChainDtos.java`, `src/test/java/com/pms/architecture/ColdChainOwnershipTest.java`
- Test: `src/test/java/com/pms/coldchain/ReadingServiceUnitTest.java`, `src/test/java/com/pms/coldchain/ColdChainApiIT.java`

**Interfaces:**
- Produces:
  - `V42`: `create schema cold`; `cold.zone_reading(id uuid pk, warehouse_id uuid not null, measured_at timestamptz not null, temp_c numeric(5,2) not null check (temp_c between -80 and 60), source varchar(20) not null default 'MANUAL', recorded_by uuid, created_at timestamptz default now(), unique (warehouse_id, measured_at))`, index `(warehouse_id, measured_at)`, append-only trigger (`cold.forbid_reading_mutation`), permissions `COLD_RECORD`, `COLD_VIEW`.
  - `record ZoneReading(UUID id, UUID warehouseId, Instant measuredAt, BigDecimal tempC)`; `interface ReadingStore { UUID insert(UUID warehouseId, Instant at, BigDecimal tempC, String source, UUID by); List<ZoneReading> between(UUID warehouseId, Instant fromInclusive, Instant toInclusive); Optional<ZoneReading> latestAtOrBefore(UUID warehouseId, Instant at); }`.
  - `ReadingService.add(UUID warehouseId, Instant at, BigDecimal tempC, UUID by): ZoneReading` (temperature outside -80..60 → `BusinessRuleException("TEMP_OUT_OF_RANGE")`; `at` more than 5 minutes after now → `BusinessRuleException("READING_IN_FUTURE")`; duplicate `(warehouseId, at)` → `ConflictException("DUPLICATE_READING", …)`).
  - Endpoints: `POST /api/v1/cold-chain/warehouses/{warehouseId}/readings` body `{factoryId, measuredAt, tempC}` (`COLD_RECORD`, `scope.canWarehouse("COLD_RECORD", factoryId, warehouseId)` else 404, `Idempotency-Key` required, fingerprint includes warehouse id), `GET /api/v1/cold-chain/warehouses/{warehouseId}/readings?factoryId=&from=&to=` (`COLD_VIEW`, same scope check, at most 1000 rows, newest last).

- [ ] **Step 1: Write failing tests**: `ReadingServiceUnitTest` (in-memory store, fixed clock) — valid reading stored and returned; -80 and 60 accepted, -80.01 and 60.01 rejected; future beyond 5 minutes rejected, 4 minutes accepted; duplicate timestamp → `DUPLICATE_READING`; null temperature or time → `IllegalArgumentException` mapped to `BusinessRuleException("READING_INVALID")`. `ColdChainOwnershipTest` — only `/com/pms/coldchain/` mentions `cold.zone_reading`. `ColdChainApiIT` (Docker): 403 without `COLD_RECORD`, 404 for a warehouse outside scope, 400 for missing `tempC`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=ReadingServiceUnitTest,ColdChainOwnershipTest` → FAIL. **Step 3: Implement.** **Step 4: Run** unit tests, `MigrationFilesTest`, full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "cold-chain temperature readings"`.

### Task 4: Stock-by-lot query for a warehouse (inventory)

**Files:**
- Create: `inventory/StockLotQuery.java`, `inventory/StockLotQueryService.java`
- Test: `src/test/java/com/pms/inventory/StockLotQueryIT.java` (Docker, compile-only if Docker off)

**Interfaces:**
- Produces: `interface StockLotQuery { record LotStock(UUID lotId, String lotNo, Instant manufacturedAt, Instant expiresAt, BigDecimal availableBase, Instant firstStockInAt) { } List<LotStock> availableLots(UUID factoryId, UUID warehouseId, UUID itemId); }`. Rows: balances in that factory and warehouse for that item with a lot, `inventory_class` in (`FG`, `RAW`, `PACKAGING`, `WIP`), `qty_on_hand - qty_reserved > 0`, lot status `AVAILABLE`, summed per lot (`availableBase` = sum over bins of `qty_on_hand - qty_reserved`); `firstStockInAt` = `min(occurred_at)` of `inv.stock_ledger` rows for the lot and warehouse with `qty_delta_base > 0`, falling back to `inv.lot.created_at` when no ledger row exists. Order by `lot_no`. Expired lots (`expires_at <= now`) are excluded.

- [ ] **Step 1: Write the IT** (lot A available with stock, lot B quarantined, lot C zero stock, lot D in another warehouse, lot E expired → only A returned; two bins of one lot are summed; `firstStockInAt` is the earliest positive ledger time). Compile only if Docker is off.
- [ ] **Step 2: Implement** with one SQL join over `inv.stock_balance`, `inv.lot`, and a grouped subquery on `inv.stock_ledger`.
- [ ] **Step 3: Run** `./mvnw -q test-compile`, `InventoryOwnershipTest`, full non-Docker suite → PASS.
- [ ] **Step 4: Commit** `git add -A fms-backend && git commit -m "available lots per warehouse query"`.

### Task 5: Thermal history and FEFO ranking (pure logic)

**Files:**
- Create: `coldchain/ThermalHistory.java`, `coldchain/FefoRanker.java`
- Test: `src/test/java/com/pms/coldchain/ThermalHistoryTest.java`, `src/test/java/com/pms/coldchain/FefoRankerTest.java`

**Interfaces:**
- Consumes: `ZoneReading`, `StockLotQuery.LotStock`, `Q10ShelfLifeRule`, `Q10Input`, `TempReading`, `RuleResult`.
- Produces:
  - `ThermalHistory.build(Instant stockedAt, Instant now, List<ZoneReading> readingsInWindow, BigDecimal tempBeforeFirst, BigDecimal refTempC): List<TempReading>`: first point at `stockedAt` with `tempBeforeFirst` (null → `refTempC`); then each reading with `measuredAt` strictly after `stockedAt` and not after `now`, in time order; last point at `now` with the last known temperature (equal timestamps collapse to the later value); `now` not after `stockedAt` → a single point list.
  - `record RankedLot(UUID lotId, String lotNo, Instant expiresAt, BigDecimal availableBase, BigDecimal remainingHours, BigDecimal consumedHours, List<String> flagCodes, int priority)`; `FefoRanker.rank(List<LotStock> lots, Function<LotStock, List<TempReading>> history, Map<String, Object> q10Params, Instant now): List<RankedLot>`: for each lot with an `expiresAt` after `now` start hours = `expiresAt - stockedAt` in hours (>0); run `Q10ShelfLifeRule` with that and its history; lots without `expiresAt` get `remainingHours` null and sort last; sort by `remainingHours` ascending, then `lotNo`; `priority` 1..n in that order; lots whose rule result has `SHELF_LIFE_EXPIRED` are kept in the list with that flag (priority after the others) so operators see them.

- [ ] **Step 1: Write failing tests**: `ThermalHistoryTest` — no readings → two points at the reference temperature (start and now); readings after stock-in become points; last point repeats the last reading temperature at `now`; reading at exactly `stockedAt` replaces the start temperature; reading after `now` ignored; `tempBeforeFirst` used for the start point; `now <= stockedAt` → one point. `FefoRankerTest` (params `q10` 2, `refTempC` 4, `lowHours` 24): two lots same expiry but one warmer history → warmer lot first (less remaining); lot with earlier expiry but cold history can rank after a later-expiry warm lot; no-expiry lot last; equal remaining hours tie-break by lot number; a lot whose decay exceeds its life is listed last with `SHELF_LIFE_EXPIRED`; priorities are 1..n; empty list → empty.
- [ ] **Step 2: Run** `./mvnw test -Dtest=ThermalHistoryTest,FefoRankerTest` → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "thermal history and FEFO ranker"`.

### Task 6: FEFO endpoint and shelf-life assessment

**Files:**
- Create: `coldchain/LotShelfLifeService.java`; modify `coldchain/ColdChainController.java`, `ColdChainDtos.java`, `engine/profile/ProfileParamValidator.java`
- Test: `src/test/java/com/pms/coldchain/LotShelfLifeServiceUnitTest.java`, extend `ColdChainApiIT`, extend `ProfileParamValidatorTest`

**Interfaces:**
- Consumes: Tasks 3–5, `ProcessProfileService.getFor(factoryId, "Q10_SHELF_LIFE", itemId, date)`, `RuleRunner.run`, `LotQuery`, `StockLotQuery`.
- Produces:
  - `ProfileParamValidator`: `Q10_SHELF_LIFE` accepts optional number `staleAfterMinutes` (> 0 when present).
  - `LotShelfLifeService.fefo(UUID factoryId, UUID warehouseId, UUID itemId): FefoResult(List<RankedLot> lots, List<String> warehouseFlags)`: missing profile → `BusinessRuleException("PROFILE_MISSING")`; per lot the readings window is `[firstStockInAt, now]` and `tempBeforeFirst` is `latestAtOrBefore(warehouse, firstStockInAt)`; `warehouseFlags` contains `TELEMETRY_STALE` when `staleAfterMinutes` is configured and the newest warehouse reading is older than that (or there is no reading at all). No trace is written (read-only advisory).
  - `LotShelfLifeService.assess(UUID factoryId, UUID warehouseId, UUID lotId, Instant deviceTime, UUID by): Assessment(UUID traceId, BigDecimal remainingHours, BigDecimal consumedHours, List<String> flagCodes)`: lot not held in that warehouse or factory → `NotFoundException`; lot without expiry → `BusinessRuleException("LOT_HAS_NO_EXPIRY")`; runs `RuleRunner.run(Q10ShelfLifeRule, …)` with trace subject `("LOT", lotId)`.
  - Endpoints: `GET /api/v1/cold-chain/fefo?factoryId=&warehouseId=&itemId=` (`COLD_VIEW`, `canWarehouse` scope else 404), `POST /api/v1/cold-chain/lots/{lotId}/assessment` body `{factoryId, warehouseId, deviceTime}` (`COLD_RECORD`, scope, `Idempotency-Key` required, fingerprint includes lot id).

- [ ] **Step 1: Write failing tests** (`LotShelfLifeServiceUnitTest` with in-memory reading store, fake `StockLotQuery`, `InMemoryProfileRepository`, fixed clock): fefo orders lots by effective remaining life using stored readings; fefo with no profile → `PROFILE_MISSING`; stale flag raised when newest reading is older than `staleAfterMinutes` and when there is no reading; not raised when fresh; no stale flag when the param is absent; assess writes one trace with subject type `LOT` and returns the rule numbers; assess for a lot not in the fake stock → `NotFoundException`; no expiry → `LOT_HAS_NO_EXPIRY`. `ProfileParamValidatorTest` — `staleAfterMinutes` 0 or a string rejected; 30 accepted. `ColdChainApiIT` additions (Docker): 403 without `COLD_VIEW`, 404 outside scope.
- [ ] **Step 2: Run** `./mvnw test -Dtest=LotShelfLifeServiceUnitTest,ProfileParamValidatorTest` → FAIL. **Step 3: Implement.** **Step 4: Run** unit tests, architecture tests (add a `coldchainUsesOnlyPublicApis` ArchUnit rule: `com.pms.coldchain..` must not depend on `com.pms.org..`, `iam`, `procurement`, `wo`, `qc`, `packing`; and nobody outside coldchain depends on it), and the full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "FEFO ranking and shelf-life assessment"`.

### Task 7: Seed doc and verification

**Files:**
- Modify: `docs/domain/seed-profiles.md`

**Interfaces:** documents `Q10_SHELF_LIFE` example `{"q10": 2.0, "refTempC": 4, "lowHours": 24, "staleAfterMinutes": 30}` (marked as example values) and the cold-chain setup order: approve the profile, record readings, call the FEFO endpoint.

- [ ] **Step 1: Add the row and the setup note.**
- [ ] **Step 2: Final verification**: `./mvnw test "-Dtest=!*IT,!SsccTest"` → all pass; `./mvnw -q test-compile` → no errors; if Docker is available run `./mvnw test -Dtest=LotQueryFactoriesIT,StockLotQueryIT,ColdChainApiIT` → pass, otherwise record "not run".
- [ ] **Step 3: Commit** `git add -A docs fms-backend && git commit -m "seed profile examples for cold chain"`.

---

## Self-Review Notes

- Spec coverage: `Q10` cold-storage thermal decay and FEFO dispatch scoring (T3–T6), telemetry-stale flag (T6), plan-4 factory gap closed for checks, QA release and the route-independent missing-check requirement (T1–T2). Door-open penalties, defrost, compressor drift, critical excursion flags, zone storage classes: later plans. Full trace graph and recall propagation: later plan.
- Type check: `LotRef.factoryIds`, `StockLotQuery.LotStock`, `ZoneReading`, `ReadingStore`, `ThermalHistory.build`, `RankedLot`, `FefoRanker.rank`, `FefoResult`, `Assessment` carry the same names wherever used.
- Known gaps carried: the FEFO ranking writes no trace (advisory read); a warehouse is a single temperature zone; reservations still use plain expiry FEFO (`ReservationService`), not effective remaining life.
