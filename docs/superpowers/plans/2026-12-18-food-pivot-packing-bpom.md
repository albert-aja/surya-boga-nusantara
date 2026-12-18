# Food Pivot Packing and BPOM Implementation Plan (pack-out checks, QA release gate, BPOM metadata)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Finished-goods lots of flagged items start in quarantine, pack-out lines record net-weight and MAP gas checks through the engine, and a QA release action moves a lot to AVAILABLE only when the latest checks pass and the BPOM batch metadata (registration number, batch-code format, expiry) is complete.

**Architecture:** No new packing-run table: packing is an ordinary work order whose BOM takes the bulk (semi-finished) item plus packaging, so the existing work-order genealogy already links bulk lot to packed lot. Two pure rules join the engine (`NET_WEIGHT`, `MAP_GAS`). `compliance` gains per-item release rules and a `LotReleaseBlocker` for BPOM metadata, and implements a new platform seam that tells work-order output which initial lot status to use. A new `packing` module holds pack checks and the QA release service. Retail and bulk packs are simply different items, each with its own item-specific profile.

**Tech Stack:** Java 21, Spring Boot, Postgres 16 + Flyway, JUnit 5. `*IT` need Docker; if Docker is off they are compile-only and must be reported as not run.

**Spec:** `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md` (Compliance, Slice 1 packing). **Source rules:** `docs/domain/food-factory-formulas-and-process-rules.md` (section 5). **Earlier plans:** foundation, intake, baking (all merged to `main`).

**Plan series:** plan 4 of N. Later: cold-chain FEFO and the full trace graph; Halal line segregation and dossiers; packaging crafting (conversion runs); thermal, ferment and frying rules; loss cost; web and mobile screens.

## Global Constraints

- Migrations append-only; next files are `V40__compliance_release_rules.sql` and `V41__packing_checks.sql`.
- Engine `core` and `rules` stay pure (`EngineBoundaryTest`). Thresholds come only from `ProcessProfile` params; rule codes `NET_WEIGHT` and `MAP_GAS`; item-specific profile wins (`ProcessProfileService.getFor(factoryId, ruleCode, itemId, date)`).
- Runs go through `RuleRunner.run(Rule<I>, UUID profileId, I input, Instant deviceTime, TraceContext ctx)`; `TraceContext(UUID factoryId, String subjectType, UUID subjectId, BigDecimal costImpact, String costCurrency)`; subject type for pack checks is `LOT`.
- Module rules: only `com.pms.compliance` mentions `compliance.*` tables and only `com.pms.packing` mentions `pack.*` tables (add `PackingOwnershipTest`, extend `ComplianceOwnershipTest`). `com.pms.wo` may use `com.pms.platform..` and `com.pms.engine..`; from inventory it may use only the classes listed in `StandaloneArchitectureTest.workOrdersUseOnlyPublicApis`. Nobody outside `com.pms.wo` may depend on `com.pms.wo`.
- Lots are released to AVAILABLE only through `LotStatusService.transitionStatus` (it consults every `LotReleaseBlocker`).
- Flag names: `UNDERWEIGHT_LEGAL_STOP`, `HIGH_GIVEAWAY_RECALIBRATE_FILLER`, `SEAL_LEAK_SUSPECTED`, `HIGH_RESIDUAL_OXYGEN`.
- Existing permission codes reused: `HALAL_VIEW`/`HALAL_MANAGE` also guard item release rules (documented ruling: they act as compliance view/manage); new codes `PACK_CHECK`, `QA_RELEASE` (V41).
- Weights in grams (`G`), gas in percent of headspace volume.

## Review Focus

- Batch-code pattern that is not a valid regex, or very long (expect: rejected at save with a coded 422; matching is whole-string `matches`, never `find`).
- Item flagged for QA release that is not lot tracked (expect: refused at save, as Halal does, because an unlotted output cannot be held).
- Work-order output for an item with no release rule (expect: unchanged behavior, lot AVAILABLE; no extra queries that can fail the output).
- QA release on a lot that is not QUARANTINE, already released, or whose item has an active `NET_WEIGHT` profile but no passing check yet (expect: 409 or 422 with a clear code, never a silent success).
- Latest check per type decides: an old blocking check followed by a passing check allows release; a passing check followed by a blocking one does not.
- Net weight on the legal edges: mean exactly equal to label, a sample exactly at `label - mav`, empty or zero-sized sample, negative weights, non-positive label weight (expect: defined result or `IllegalArgumentException`, never divide by zero).
- A BPOM-required lot with a Halal hold or a failed QC (expect: release still refused by the existing blockers).

---

## File Structure

- Create (engine rules): `engine/rules/NetWeightInput.java`, `NetWeightRule.java`, `MapGasInput.java`, `MapGasRule.java`.
- Modify: `engine/profile/ProfileParamValidator.java`, `wo/WorkOrderExecutionService.java` (output), `src/test/java/com/pms/architecture/ComplianceOwnershipTest.java`, `docs/domain/seed-profiles.md`.
- Create (platform seam): `platform/compliance/OutputReleaseGate.java`.
- Create (compliance): `compliance/ReleaseRules.java`, `ReleaseRuleStore.java`, `JdbcReleaseRuleStore.java`, `ReleaseRuleService.java`, `BpomMetadataCheck.java`, `BpomReleaseBlocker.java`, `OutputReleaseGateService.java`, plus additions to `ComplianceController.java` and `ComplianceDtos.java`.
- Create (packing): `packing/PackCheck.java`, `PackCheckStore.java`, `JdbcPackCheckStore.java`, `LotLookup.java`, `LotQueryLookup.java`, `PackCheckService.java`, `QaReleaseService.java`, `LotReleaser.java`, `PackingController.java`, `PackingDtos.java`.
- Migrations: `V40__compliance_release_rules.sql`, `V41__packing_checks.sql`.
- Java under `fms-backend/src/main/java/com/pms/`; tests mirror packages under `src/test/java/com/pms/`.

---

### Task 1: Net weight rule (pure)

**Files:**
- Create: `engine/rules/NetWeightInput.java`, `NetWeightRule.java`
- Test: `src/test/java/com/pms/engine/rules/NetWeightRuleTest.java`

**Interfaces:**
- Consumes: `Rule<I>`, `RuleResult`, `Flag`, `Severity`, `RuleParams`.
- Produces: `record NetWeightInput(List<BigDecimal> sampleWeightsG, BigDecimal unitsInLot)` (`unitsInLot` may be null); `NetWeightRule implements Rule<NetWeightInput>`, `code() == "NET_WEIGHT"`. Params: `labelWeightG` (> 0), `mavG` (> 0, the tolerable negative error), `giveawayWarnG` (>= 0), `maxT1SharePct` (>= 0; share of samples allowed below `labelWeightG - mavG`). Metrics: `sampleCount`, `meanG` (scale 3), `minG`, `giveawayPerUnitG` (`max(0, meanG - labelWeightG)`, scale 3), `giveawayKg` (`giveawayPerUnitG * unitsInLot / 1000`, scale 3, only when `unitsInLot` given), `t1SharePct` (scale 2). Flags: `UNDERWEIGHT_LEGAL_STOP` (BLOCK) when any of: `meanG < labelWeightG`, any sample `< labelWeightG - 2*mavG`, `t1SharePct > maxT1SharePct`; `HIGH_GIVEAWAY_RECALIBRATE_FILLER` (WARN) when `giveawayPerUnitG > giveawayWarnG` (can appear with no block).

- [ ] **Step 1: Write failing tests** (label 500 g, mav 15, warn 5, maxT1 2.5): samples 502, 503, 501, 504 → mean 502.500, giveaway 2.500, no flags; same with `unitsInLot` 1000 → `giveawayKg` 2.500; samples mean 510 (all ~510) → `HIGH_GIVEAWAY_RECALIBRATE_FILLER` only; mean exactly 500.000 → no block; mean 499 → `UNDERWEIGHT_LEGAL_STOP`; one sample 469 (below 500 − 30) with mean ≥ 500 → block; samples where 1 of 20 is 480 (below T1 485, above T2 470) and mean ≥ 500 → `t1SharePct` 5.00 > 2.5 → block; same with 1 of 50 (2.00) → no block; a sample exactly 485 is not below T1; empty list, null list, zero or negative weight, `unitsInLot` negative → `IllegalArgumentException`; `labelWeightG` 0 or missing param → `IllegalArgumentException` naming it.
- [ ] **Step 2: Run** `./mvnw test -Dtest=NetWeightRuleTest` in `fms-backend` → FAIL (classes missing).
- [ ] **Step 3: Implement** with `BigDecimal` only (`RoundingMode.HALF_UP`); steps list shows mean, giveaway and T1 share.
- [ ] **Step 4: Run** the test plus `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "net weight rule"`.

### Task 2: MAP gas rule (pure)

**Files:**
- Create: `engine/rules/MapGasInput.java`, `MapGasRule.java`
- Test: `src/test/java/com/pms/engine/rules/MapGasRuleTest.java`

**Interfaces:**
- Produces: `record MapGasInput(BigDecimal o2Pct, BigDecimal co2Pct, Boolean sealTestPassed)` (`co2Pct` and `sealTestPassed` may be null); `MapGasRule implements Rule<MapGasInput>`, `code() == "MAP_GAS"`. Params: `o2MaxPct` (>= 0); optional `co2MinPct`, `co2MaxPct` (both or neither; min <= max). Metrics: `o2Pct`, `co2Pct` (when given). Flags: `HIGH_RESIDUAL_OXYGEN` (BLOCK) when `o2Pct > o2MaxPct`; `SEAL_LEAK_SUSPECTED` (BLOCK) when `sealTestPassed` is `false`; `SEAL_LEAK_SUSPECTED` (WARN) when no failed seal test but `co2Pct` is outside `[co2MinPct, co2MaxPct]` (if the block form is already raised, do not add the warn form).

- [ ] **Step 1: Write failing tests** (o2Max 2.0, co2 band 20–40): o2 1.5, co2 30, seal true → no flags; o2 2.0 → no flag (edge); o2 2.1 → `HIGH_RESIDUAL_OXYGEN`; seal false → block `SEAL_LEAK_SUSPECTED`; co2 45 with seal null → warn-severity `SEAL_LEAK_SUSPECTED`; co2 45 with seal false → exactly one `SEAL_LEAK_SUSPECTED` and it is BLOCK; co2 null with band params present → no co2 check; null or negative `o2Pct`, `o2Pct` > 100, `co2Pct` outside 0–100 → `IllegalArgumentException`; only one of the co2 band params, or min > max, or missing `o2MaxPct` → `IllegalArgumentException` naming it.
- [ ] **Step 2: Run** `./mvnw test -Dtest=MapGasRuleTest` → FAIL. **Step 3: Implement.** **Step 4: Run** with `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "MAP gas rule"`.

### Task 3: Profile validation for the new rules

**Files:**
- Modify: `engine/profile/ProfileParamValidator.java`
- Test: extend `src/test/java/com/pms/engine/profile/ProfileParamValidatorTest.java`

**Interfaces:**
- Produces: `ProfileParamValidator.validate` accepts `NET_WEIGHT` (numbers `labelWeightG`, `mavG`, `giveawayWarnG`, `maxT1SharePct`; `labelWeightG` and `mavG` must be > 0, the others >= 0) and `MAP_GAS` (number `o2MaxPct`; optional numbers `co2MinPct`, `co2MaxPct`, both or neither, min <= max). Also close the known gaps from earlier reviews for the new codes and for `BAKERS_PERCENT`/`MOISTURE_CURVE`: positive limits must be > 0 and `hydrationMinPct <= hydrationMaxPct` when both present.

- [ ] **Step 1: Write failing tests**: valid `NET_WEIGHT` and `MAP_GAS` pass; `labelWeightG` 0 rejected naming the key; `mavG` negative rejected; only `co2MinPct` rejected; `co2MinPct` > `co2MaxPct` rejected; `BAKERS_PERCENT` with `mixerMaxKg` 0 rejected and with min 80 / max 70 rejected; `MOISTURE_CURVE` with `targetLossPct` 0 rejected.
- [ ] **Step 2: Run** `./mvnw test -Dtest=ProfileParamValidatorTest` → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS (existing validator tests stay green).
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "validate pack-out profile params"`.

### Task 4: Per-item release rules and the BPOM metadata blocker

**Files:**
- Create: `db/migration/V40__compliance_release_rules.sql`, `compliance/ReleaseRules.java`, `ReleaseRuleStore.java`, `JdbcReleaseRuleStore.java`, `ReleaseRuleService.java`, `BpomMetadataCheck.java`, `BpomReleaseBlocker.java`
- Modify: `compliance/ComplianceController.java`, `compliance/ComplianceDtos.java`, `src/test/java/com/pms/architecture/ComplianceOwnershipTest.java` (add `item_release_rule`)
- Test: `src/test/java/com/pms/compliance/BpomMetadataCheckTest.java`, `ReleaseRuleServiceUnitTest.java`, `BpomReleaseBlockerUnitTest.java`

**Interfaces:**
- Consumes: `ItemQuery.find(UUID)` (public `ItemInfo.lotTracked()`), `LotQuery.find(UUID): Optional<LotInfo(id, itemId, lotNo, expiresAt, status)>`, `LotReleaseBlocker` (`Optional<String> blockReason(UUID lotId)`).
- Produces:
  - `V40`: `compliance.item_release_rule(item_id uuid primary key, bpom_required boolean not null default false, qa_release_required boolean not null default false, bpom_reg_no varchar(40), batch_code_pattern varchar(200), updated_at timestamptz default now())`.
  - `record ReleaseRules(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String bpomRegNo, String batchCodePattern)`; `interface ReleaseRuleStore { Optional<ReleaseRules> find(UUID itemId); void upsert(ReleaseRules r); }`.
  - `BpomMetadataCheck.reasons(ReleaseRules rules, String lotNo, Instant expiresAt): List<String>`: empty when `!rules.bpomRequired()`; otherwise adds "BPOM registration number missing" when `bpomRegNo` is blank, "batch code X does not match the registered format" when `batchCodePattern` is non-blank and `lotNo` does not `matches` it, and "expiry date missing" when `expiresAt` is null.
  - `ReleaseRuleService.save(UUID itemId, boolean bpomRequired, boolean qaReleaseRequired, String regNo, String pattern): ReleaseRules` (item must exist else `NotFoundException`; if either flag is true the item must be lot tracked else `BusinessRuleException("RELEASE_RULE_NEEDS_LOT_TRACKING")`; `bpomRequired` needs a non-blank `regNo` else `BusinessRuleException("BPOM_REG_NO_REQUIRED")`; pattern longer than 200 or not compilable → `BusinessRuleException("BATCH_PATTERN_INVALID")`; `regNo` trimmed, max 40) and `find(UUID itemId): Optional<ReleaseRules>`.
  - `BpomReleaseBlocker implements LotReleaseBlocker`: looks up the lot via `LotQuery`, the rules via the store; returns the reasons joined by "; " prefixed "BPOM metadata incomplete: " or empty; unknown lot → empty.
  - Endpoints: `GET /api/v1/compliance/items/{itemId}/release-rules` (`HALAL_VIEW`), `PUT /api/v1/compliance/items/{itemId}/release-rules` body `{bpomRequired, qaReleaseRequired, bpomRegNo, batchCodePattern}` (`HALAL_MANAGE`, org-wide, audited `ITEM_RELEASE_RULES_SET`).

- [ ] **Step 1: Write failing tests**: `BpomMetadataCheckTest` — not BPOM-required → empty even with everything missing; missing reg no → one reason; lot `PRD-2612-001` against pattern `PRD-\d{4}-\d{3}` → none; `XPRD-2612-001` against the same pattern → mismatch (whole-string match, not find); null expiry → reason; all three problems → three reasons; blank pattern → no format check; null lot number with a pattern → mismatch reason. `ReleaseRuleServiceUnitTest` (in-memory store, item stub as in `HalalCertificateServiceUnitTest`) — unknown item → not found; non-lot-tracked with a flag true → `RELEASE_RULE_NEEDS_LOT_TRACKING`; both flags false on a non-lot-tracked item is fine; BPOM without reg no → `BPOM_REG_NO_REQUIRED`; pattern `(` → `BATCH_PATTERN_INVALID`; 201-char pattern → `BATCH_PATTERN_INVALID`; saved values trimmed. `BpomReleaseBlockerUnitTest` — no rules → empty; BPOM item with incomplete metadata → reason text starts "BPOM metadata incomplete"; complete → empty; unknown lot → empty.
- [ ] **Step 2: Run** `./mvnw test -Dtest=BpomMetadataCheckTest,ReleaseRuleServiceUnitTest,BpomReleaseBlockerUnitTest,ComplianceOwnershipTest` → FAIL.
- [ ] **Step 3: Implement** migration, records, store (JDBC upsert `on conflict (item_id) do update`), service, check, blocker, controller methods and DTOs.
- [ ] **Step 4: Run** the same tests, `MigrationFilesTest`, and the full non-Docker suite `./mvnw test "-Dtest=!*IT,!SsccTest"` → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "BPOM release rules and metadata blocker"`.

### Task 5: Work-order output starts flagged lots in quarantine

**Files:**
- Create: `platform/compliance/OutputReleaseGate.java`, `compliance/OutputReleaseGateService.java`
- Modify: `wo/WorkOrderExecutionService.java` (inside `output(...)`)
- Test: `src/test/java/com/pms/compliance/OutputReleaseGateServiceUnitTest.java`, `src/test/java/com/pms/wo/WorkOrderOutputReleaseIT.java` (Docker, compile-only if Docker off)

**Interfaces:**
- Consumes: Task 4 `ReleaseRuleStore`.
- Produces: `interface OutputReleaseGate { String initialLotStatus(UUID itemId); }` returning `"QUARANTINE"` or `"AVAILABLE"`; `OutputReleaseGateService implements OutputReleaseGate`: `QUARANTINE` when the item has rules with `bpomRequired || qaReleaseRequired`, else `AVAILABLE` (no rules → `AVAILABLE`). In `WorkOrderExecutionService.output`, build the lot spec with the five-argument `LotSpec(lotNo, null, manufacturedAt, expiresAt, status)` where `status` comes from `ObjectProvider<OutputReleaseGate>` (absent gate → `"AVAILABLE"`). No other change to output behavior.

- [ ] **Step 1: Write failing tests**: `OutputReleaseGateServiceUnitTest` — no rules → `AVAILABLE`; rules with both flags false → `AVAILABLE`; `bpomRequired` → `QUARANTINE`; `qaReleaseRequired` only → `QUARANTINE`. `WorkOrderOutputReleaseIT` (Docker): output for a flagged lot-tracked item leaves the lot `QUARANTINE`; output for an unflagged item leaves it `AVAILABLE` (follow the fixture style of `IncomingQcFlowIT`).
- [ ] **Step 2: Run** `./mvnw test -Dtest=OutputReleaseGateServiceUnitTest` → FAIL. **Step 3: Implement.** Read `WorkOrderExecutionService.output` first and change only the `LotSpec` construction and the constructor to take the `ObjectProvider`.
- [ ] **Step 4: Run** the unit test, `StandaloneArchitectureTest`, `WorkOrderOwnershipTest` and the full non-Docker suite → PASS; compile the IT.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "quarantine flagged output lots"`.

### Task 6: Pack checks (net weight and MAP) on a lot

**Files:**
- Create: `db/migration/V41__packing_checks.sql`, `packing/PackCheck.java`, `PackCheckStore.java`, `JdbcPackCheckStore.java`, `LotLookup.java`, `LotQueryLookup.java`, `PackCheckService.java`, `PackingController.java`, `PackingDtos.java`, `src/test/java/com/pms/architecture/PackingOwnershipTest.java`
- Test: `src/test/java/com/pms/packing/PackCheckServiceUnitTest.java`, `src/test/java/com/pms/packing/PackingApiIT.java`

**Interfaces:**
- Consumes: Tasks 1–3, `RuleRunner`, `ProcessProfileService.getFor`, `LotQuery`, `ScopeGuard`, `IdempotencyService`.
- Produces:
  - `V41`: `pack.pack_check(id uuid pk, factory_id uuid not null, lot_id uuid not null, item_id uuid not null, check_type varchar(12) not null check in ('NET_WEIGHT','MAP'), trace_id uuid not null references engine.calculation_trace(id), flag_codes text not null, blocking boolean not null, created_by uuid, created_at timestamptz not null default now())` with index `(lot_id, check_type, created_at)`, append-only trigger (function `pack.forbid_check_mutation`), permissions `PACK_CHECK` and `QA_RELEASE` granted to `SUPER_ADMIN` and `FACTORY_MANAGER`, `VIEWER` gets none.
  - `record PackCheck(UUID id, UUID factoryId, UUID lotId, UUID itemId, String checkType, UUID traceId, String flagCodes, boolean blocking, java.time.Instant createdAt)`; `interface PackCheckStore { void insert(PackCheck c, UUID by); List<PackCheck> forLot(UUID lotId); Optional<PackCheck> latest(UUID lotId, String checkType); }`; `record LotRef(UUID lotId, UUID itemId, String status)`; `interface LotLookup { Optional<LotRef> find(UUID lotId); }` (adapter over `LotQuery`).
  - `PackCheckService`: `PackCheck runNetWeight(UUID factoryId, UUID lotId, List<BigDecimal> sampleWeightsG, BigDecimal unitsInLot, Instant deviceTime, UUID by)` and `PackCheck runMap(UUID factoryId, UUID lotId, BigDecimal o2Pct, BigDecimal co2Pct, Boolean sealTestPassed, Instant deviceTime, UUID by)`. Unknown lot → `NotFoundException`; lot not `QUARANTINE` or `AVAILABLE` (for example `REJECTED`, `EXPIRED`) → `ConflictException`; no active profile for the lot's item → `BusinessRuleException("PROFILE_MISSING")`; rule input errors → `BusinessRuleException("RULE_INPUT_INVALID")`; `blocking` = any BLOCK flag; flags stored comma-separated; trace subject `("LOT", lotId)`.
  - Endpoints: `POST /api/v1/packing/lots/{lotId}/checks/net-weight` body `{factoryId, sampleWeightsG[], unitsInLot, deviceTime}`, `POST .../checks/map` body `{factoryId, o2Pct, co2Pct, sealTestPassed, deviceTime}` (both `PACK_CHECK`, factory scope else 404, `Idempotency-Key` required with a fingerprint that includes the path lot id), `GET .../checks` (`QC_VIEW`).

- [ ] **Step 1: Write failing tests** (`PackCheckServiceUnitTest`, in-memory store, fake lot lookup, `InMemoryProfileRepository`, in-memory traces, `ProfileTestSupport.activate`): net weight with samples around label 500 g and profile → stored non-blocking check with a `NET_WEIGHT` trace; underweight samples → blocking with `UNDERWEIGHT_LEGAL_STOP`; map with o2 3.0 and `o2MaxPct` 2.0 → blocking `HIGH_RESIDUAL_OXYGEN`; map ok → non-blocking, empty flags; lot `REJECTED` → `ConflictException`; unknown lot → `NotFoundException`; no profile → `PROFILE_MISSING`; bad input (empty samples) → `RULE_INPUT_INVALID`; an item-specific profile wins over a factory-wide one for the lot's item. `PackingOwnershipTest`: only `com.pms.packing` mentions `pack.pack_check`. `PackingApiIT` (Docker): 403 without `PACK_CHECK`, 404 for an unknown lot, 400 for a missing `deviceTime`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=PackCheckServiceUnitTest,PackingOwnershipTest` → FAIL. **Step 3: Implement.** **Step 4: Run** the unit tests, architecture tests, `MigrationFilesTest` and the full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "pack-out net weight and MAP checks"`.

### Task 7: QA release of a lot

**Files:**
- Create: `packing/QaReleaseService.java`, `packing/LotReleaser.java`, `packing/InventoryLotReleaser.java`; modify `packing/PackingController.java`, `packing/PackingDtos.java`
- Test: `src/test/java/com/pms/packing/QaReleaseServiceUnitTest.java`, extend `PackingApiIT`

**Interfaces:**
- Consumes: Task 6 store and lookup, `ProcessProfileService.resolveActive(factoryId, ruleCode, itemId, date)`, `LotStatusService.transitionStatus(UUID lotId, UUID factoryId, String targetStatus, String sourceDocType, UUID sourceDocId, String reason)` (MANDATORY transaction; consults all blockers, so Halal holds and BPOM metadata are enforced there).
- Produces: port `interface LotReleaser { void release(UUID lotId, UUID factoryId, String reason); }` (adapter calls `transitionStatus(..., "AVAILABLE", "QA_RELEASE", lotId, reason)`); `QaReleaseService.release(UUID factoryId, UUID lotId, String note, UUID by): LotRef`. Rules in order: unknown lot → `NotFoundException`; lot status not `QUARANTINE` → `ConflictException("LOT_NOT_IN_QUARANTINE")`; note required (>= 10 characters) else `BusinessRuleException("RELEASE_NOTE_REQUIRED")`; for each check type whose profile is active for the lot's item (`NET_WEIGHT` and `MAP_GAS`; check type names `NET_WEIGHT` and `MAP`) the latest check must exist and be non-blocking, otherwise `BusinessRuleException("PACK_CHECK_REQUIRED" | "BLOCKING_PACK_CHECK", message naming the type)`; then `releaser.release(...)`. A `BusinessRuleException` from inventory (`LOT_ON_COMPLIANCE_HOLD`) passes through unchanged. Endpoint `POST /api/v1/packing/lots/{lotId}/qa-release` body `{factoryId, note}` (`QA_RELEASE`, factory scope else 404, `Idempotency-Key` required, audited `LOT_QA_RELEASED`).

- [ ] **Step 1: Write failing tests**: lot AVAILABLE → `LOT_NOT_IN_QUARANTINE`; short note → `RELEASE_NOTE_REQUIRED`; item with active `NET_WEIGHT` profile and no check → `PACK_CHECK_REQUIRED` naming net weight; blocking latest check → `BLOCKING_PACK_CHECK`; older blocking then newer passing → released; passing then newer blocking → refused; item with no active pack profiles and no checks → released; both profiles active with only a net-weight pass → `PACK_CHECK_REQUIRED` for MAP; releaser failure with `LOT_ON_COMPLIANCE_HOLD` propagates with its code; successful release calls the releaser once with the note. `PackingApiIT` additions (Docker): 403 without `QA_RELEASE`, 404 unknown lot.
- [ ] **Step 2: Run** `./mvnw test -Dtest=QaReleaseServiceUnitTest` → FAIL. **Step 3: Implement.** **Step 4: Run** unit tests and the full non-Docker suite → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "QA release of packed lots"`.

### Task 8: Seed doc and verification

**Files:**
- Modify: `docs/domain/seed-profiles.md`

**Interfaces:** documents example params `NET_WEIGHT` `{"labelWeightG": 500, "mavG": 15, "giveawayWarnG": 5, "maxT1SharePct": 2.5}` and `MAP_GAS` `{"o2MaxPct": 2.0, "co2MinPct": 20, "co2MaxPct": 40}` (marked as example values), plus the setup order for a BPOM item: mark lot tracked, `PUT /api/v1/compliance/items/{id}/release-rules`, activate profiles, then production output starts in quarantine and `POST /api/v1/packing/lots/{lotId}/qa-release` releases it.

- [ ] **Step 1: Add the rows and the setup note.**
- [ ] **Step 2: Final verification**: `./mvnw test "-Dtest=!*IT,!SsccTest"` → all pass; `./mvnw -q test-compile` → no errors; if Docker is available run `./mvnw test -Dtest=WorkOrderOutputReleaseIT,PackingApiIT` → pass, otherwise record "not run".
- [ ] **Step 3: Commit** `git add -A docs fms-backend && git commit -m "seed profile examples for packing"`.

---

## Self-Review Notes

- Spec coverage: net weight compliance and giveaway (T1, T6), MAP gas and seal integrity (T2, T6), packing as work orders with existing genealogy (architecture), retail and bulk packs as separate items with item-specific profiles (T6 profile resolution), BPOM registration and batch metadata blocking QA release (T4), QA hold and release gate before stock is dispatchable (T5, T7). Shipper cases and carton labels, giveaway cost, packaging crafting, FEFO and full trace graph: later plans.
- Type check: `ReleaseRules`, `ReleaseRuleStore`, `OutputReleaseGate`, `BpomMetadataCheck`, `PackCheck`, `PackCheckStore`, `LotLookup`/`LotRef`, `LotReleaser` carry the same names wherever used.
- Known gaps carried: a repeat output into an already existing AVAILABLE lot does not re-quarantine it (inventory behavior, unchanged); item release rules reuse the Halal permission codes; no cost on giveaway yet.
