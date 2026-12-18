# Food Pivot Process Rules Implementation Plan (thermal, cooling, freezing, frying oil, brine, seasoning, Pearson, fermentation, CIP)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the remaining process rules of `docs/domain/food-factory-formulas-and-process-rules.md` (sections 1–5) as pure engine rules with versioned profiles, and one generic, permissioned endpoint that runs any of them against an approved profile and records a `CalculationTrace`.

**Rules added (code → flags from the source document):** `PU_STERILITY` (`KILL_STEP_VERIFIED`, `UNDER_PROCESSED_HOLD`, `OVER_PROCESSED_QUALITY_LOSS`), `RAPID_COOLING` (`COOLING_ON_TRACK`, `DANGER_ZONE_BREACH_QUARANTINE`), `FREEZING_TIME` (`SLOW_FREEZE_ICE_CRYSTAL_RISK`, `CORE_TEMP_NOT_REACHED`), `FRYING_OIL` (`OIL_FILTER_NEEDED`, `OIL_DISCARD_MANDATORY`), `BRINE` (`NITRITE_LIMIT_EXCEEDED`, `UNDER_SALTED_SPOILAGE_RISK`), `SEASONING_RATIO` (`SEASONING_UNDER_APPLIED`, `SEASONING_OVER_APPLIED`, `CLUMPING_RISK`), `PEARSON_STANDARDIZATION` (`DOSING_ADJUSTED`, `OUT_OF_CORRECTION_RANGE`), `FERMENTATION` (`STAGE_LAG`, `STAGE_ACTIVE`, `STAGE_CONDITIONING`, `HARVEST_WINDOW_OPEN`, `HARVEST_WINDOW_MISSED`, `TEMP_DRIFT_WARM`, `TEMP_DRIFT_COOL`, `STUCK_FERMENTATION`, `OVER_ACIDIFICATION_RISK`, `CONTAMINATION_OR_ANOMALY`), `CIP_VERIFY` (`CIP_VERIFIED`, `CIP_FAILED_RESANITIZE`).

**Architecture:** Nine pure classes in `com.pms.engine.rules` (no Spring, no clock, no I/O; `EngineBoundaryTest`). `ProfileParamValidator` learns every new rule's params. A new `process` module holds a rule registry (rule code → rule + input type), a service that runs a rule through `RuleRunner`, and two endpoints (run, read back). Rules are advisory: they report flags and metrics and write a trace; they do not block work orders or lots in this plan. Not covered (later): door-open/defrost cold-chain flags, OEE, shrinkage/loss cost, binding a rule to a work-order step.

**Tech Stack:** Java 21, Spring Boot, Postgres 16 + Flyway, JUnit 5, Jackson 3 (`tools.jackson`). `*IT` need Docker; if Docker is off they are compile-only and must be reported as not run.

**Spec:** `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md` (Engine design: three reusable patterns). **Earlier plans:** foundation, intake, baking, packing, cold chain, trace (merged to `main`).

## Global Constraints

- Migration append-only: next file is `V46__process_check_permission.sql`.
- Rules are pure functions `(input, params) -> RuleResult`; use `BigDecimal` for decisions (`Math.pow` only where the formula needs an exponent, then convert); bad input or bad params → `IllegalArgumentException` naming the field; never NPE or divide by zero.
- Thresholds are profile params, never constants. Profile rule codes equal the rule codes above; profiles are factory-wide or item-specific (`ProcessProfileService.getFor(factoryId, ruleCode, itemId, date)`).
- Input records are public top-level records in `com.pms.engine.rules` (the registry converts JSON into them with Jackson).
- `com.pms.process` may depend only on `com.pms.engine`, `com.pms.platform` and Jackson; it has no tables. Nobody outside `com.pms.process` depends on it. Add the matching ArchUnit rules.
- New permission `PROCESS_CHECK` (V46) for `SUPER_ADMIN`, `FACTORY_MANAGER`; `PROCESS_VIEW` for those two and `VIEWER`. Scope check: `ScopeGuard.can(permission, factoryId)`.
- Time series rules take readings with `TempReading(Instant at, BigDecimal tempC)` (existing record) and require strictly increasing times.

## Rule definitions (the contract for the tests)

1. **`PU_STERILITY`** — input `ThermalInput(List<TempReading> readings)`. Params `refTempC`, `zC` (>0), `targetPu` (>0), optional `maxPu` (>= `targetPu`). Lethal rate `L = 10^((T - refTempC)/zC)`. `pu` = sum over intervals of `(L_i + L_{i+1})/2 * minutes` (trapezoid), scale 2. Flags: `pu >= targetPu` → `KILL_STEP_VERIFIED` (INFO), else `UNDER_PROCESSED_HOLD` (BLOCK); `maxPu` given and `pu > maxPu` → also `OVER_PROCESSED_QUALITY_LOSS` (WARN). Fewer than 2 readings → `pu` 0.
2. **`RAPID_COOLING`** — input `CoolingInput(List<TempReading> readings, Instant asOf)`. Params `hotC`, `midC`, `coldC` (`hotC > midC > coldC`), `stage1MaxMinutes`, `stage2MaxMinutes` (> 0). Start = first reading with `tempC >= hotC` (none → `IllegalArgumentException`); `t1` = first later reading with `tempC <= midC`; `t2` = first reading after `t1` with `tempC <= coldC`. Stage 1 elapsed = `(t1 or asOf) - start`; stage 2 (only once `t1` exists) = `(t2 or asOf) - t1`. Breach when an elapsed time is greater than its max. Metrics `stage1Minutes`, `stage2Minutes` (when applicable), scale 1. Flags: any breach → `DANGER_ZONE_BREACH_QUARANTINE` (BLOCK), else `COOLING_ON_TRACK` (INFO). `asOf` null or before the last reading → `IllegalArgumentException`. Reading times are used as they are (no interpolation).
3. **`FREEZING_TIME`** (Plank) — input `FreezingInput(BigDecimal thicknessM, BigDecimal airTempC, BigDecimal actualHours, BigDecimal finalCoreTempC)`. Params `freezingPointC`, `targetCoreC`, `densityKgM3`, `latentHeatJPerKg`, `conductivityWPerMK`, `filmCoeffWPerM2K` (all > 0 except the two temperatures), `shapeP`, `shapeR` (> 0), `slowFactor` (>= 1). `airTempC` must be below `freezingPointC`. `estimatedHours = densityKgM3 * latentHeatJPerKg / (freezingPointC - airTempC) * (shapeP * a / h + shapeR * a^2 / k) / 3600` with `a = thicknessM`, `h = filmCoeffWPerM2K`, `k = conductivityWPerMK`; scale 3. Flags: `actualHours > estimatedHours * slowFactor` → `SLOW_FREEZE_ICE_CRYSTAL_RISK` (WARN); `finalCoreTempC > targetCoreC` → `CORE_TEMP_NOT_REACHED` (BLOCK).
4. **`FRYING_OIL`** — input `FryingOilInput(BigDecimal tpmPct, BigDecimal ffaPct, BigDecimal operatingHours, int batchCount)`. Params `tpmFilterPct`, `tpmDiscardPct`, `ffaFilterPct`, `ffaDiscardPct` (filter <= discard), optional `maxHours`, `maxBatches`. Any of TPM or FFA at or above its discard value → `OIL_DISCARD_MANDATORY` (BLOCK, and no filter flag); else any of TPM or FFA at or above its filter value, or hours at or above `maxHours`, or batches at or above `maxBatches` → `OIL_FILTER_NEEDED` (WARN). Negative inputs rejected.
5. **`BRINE`** — input `BrineInput(BigDecimal saltMassKg, BigDecimal waterMassKg, BigDecimal productWaterMassKg, BigDecimal nitritePpm)` (`nitritePpm` may be null). `finalSaltPct = salt / (water + productWater + salt) * 100`, scale 3. Params `saltMinPct`, optional-unless-used `nitriteMaxPpm`. Flags: `finalSaltPct < saltMinPct` → `UNDER_SALTED_SPOILAGE_RISK` (BLOCK); `nitritePpm > nitriteMaxPpm` → `NITRITE_LIMIT_EXCEEDED` (BLOCK; `nitriteMaxPpm` is required when `nitritePpm` is given). Total mass zero → `IllegalArgumentException`.
6. **`SEASONING_RATIO`** — input `SeasoningInput(BigDecimal seasoningKg, BigDecimal baseKg)`. `gPerKg = seasoningKg * 1000 / baseKg`, scale 2. Params `minGPerKg`, `maxGPerKg`, `clumpingGPerKg` (`min <= max <= clumping`). Flags `SEASONING_UNDER_APPLIED` (below min, WARN), `SEASONING_OVER_APPLIED` (above max, WARN), `CLUMPING_RISK` (above clumping, WARN; raised in addition to over-applied). `baseKg` <= 0 rejected.
7. **`PEARSON_STANDARDIZATION`** — input `PearsonInput(BigDecimal lowPct, BigDecimal highPct, BigDecimal targetPct, BigDecimal batchMassKg)`; `lowPct < highPct`, `batchMassKg > 0`. If `targetPct` is outside `[lowPct, highPct]` → `OUT_OF_CORRECTION_RANGE` (BLOCK), no masses. Otherwise `highKg = batchMassKg * (targetPct - lowPct) / (highPct - lowPct)`, `lowKg = batchMassKg - highKg` (scale 3) and `DOSING_ADJUSTED` (INFO). No params (empty map allowed).
8. **`FERMENTATION`** — input `FermentInput(List<FermentReading> readings, Instant asOf)` with `FermentReading(Instant at, BigDecimal brix, BigDecimal ph, BigDecimal tempC)` (all fields required, times strictly increasing, `asOf` not before the last reading). Params `targetTempC`, `tempToleranceC` (>= 0), `lagHours`, `activeBrixDropPerHour` (> 0), `targetPh`, `overAcidPh` (< `targetPh`), `harvestStartHours`, `harvestEndHours` (`start <= end`), `anomalyBrixRise`, `anomalyPhRise` (>= 0). Derived: `elapsedHours = asOf - first.at`; `brixDropRatePerHour = (prev.brix - last.brix) / hours` over the last interval (absent with one reading); last pH and temperature are those of the last reading. Stage (exactly one): rate >= `activeBrixDropPerHour` → `STAGE_ACTIVE`; else last pH <= `targetPh` → `STAGE_CONDITIONING`; else `elapsedHours <= lagHours` → `STAGE_LAG`; else `STUCK_FERMENTATION` (BLOCK). Also: last pH <= `targetPh` and `harvestStartHours <= elapsed <= harvestEndHours` → `HARVEST_WINDOW_OPEN`; `elapsed > harvestEndHours` → `HARVEST_WINDOW_MISSED` (WARN); last temperature above `targetTempC + tempToleranceC` → `TEMP_DRIFT_WARM`, below `targetTempC - tempToleranceC` → `TEMP_DRIFT_COOL` (WARN); last pH below `overAcidPh` → `OVER_ACIDIFICATION_RISK` (WARN); any consecutive pair where brix rose by more than `anomalyBrixRise` or pH rose by more than `anomalyPhRise` → `CONTAMINATION_OR_ANOMALY` (BLOCK). Metrics `elapsedHours`, `brixDropRatePerHour`, `lastPh`, `lastBrix`, `lastTempC`.
9. **`CIP_VERIFY`** — input `CipInput(List<CipStep> steps)` with `CipStep(String stage, BigDecimal durationMin, BigDecimal avgTempC, BigDecimal concentrationPct, BigDecimal flowLpm)`, stage one of `WASH`, `RINSE`, `SANITIZE` (case-insensitive, each at most once; a missing stage is a failed check, not an error). Params `washMinMinutes`, `rinseMinMinutes`, `sanitizeMinMinutes`, `washMinTempC`, `sanitizeMinTempC`, `washConcMinPct`, `washConcMaxPct`, `sanitizeConcMinPct`, `sanitizeConcMaxPct`, `minFlowLpm`. Checks: each stage present; duration >= its minimum; wash and sanitize temperature >= their minimums; wash and sanitize concentration within their ranges; flow >= `minFlowLpm` for every present stage. Metric `failedChecks` (count). Any failure → `CIP_FAILED_RESANITIZE` (BLOCK) and the `steps` text names each failure; none → `CIP_VERIFIED` (INFO).

---

## File Structure

- Create (engine rules, all under `fms-backend/src/main/java/com/pms/engine/rules/`): `ThermalInput`, `PuSterilityRule`, `CoolingInput`, `RapidCoolingRule`, `FreezingInput`, `FreezingTimeRule`, `FryingOilInput`, `FryingOilRule`, `BrineInput`, `BrineRule`, `SeasoningInput`, `SeasoningRatioRule`, `PearsonInput`, `PearsonStandardizationRule`, `FermentReading`, `FermentInput`, `FermentationRule`, `CipStep`, `CipInput`, `CipVerifyRule`.
- Modify: `engine/profile/ProfileParamValidator.java`, `docs/domain/seed-profiles.md`, `src/test/java/com/pms/architecture/StandaloneArchitectureTest.java`.
- Create (engine read side): `engine/trace/CalculationTraceReader.java`, `engine/trace/JdbcCalculationTraceReader.java`.
- Create (process): `process/RuleRegistry.java`, `process/ProcessCheckService.java`, `process/ProcessController.java`, `process/ProcessDtos.java`.
- Migration: `V46__process_check_permission.sql`. Tests mirror packages under `src/test/java/com/pms/`.

---

### Task 1: Thermal rules (`PU_STERILITY`, `RAPID_COOLING`)

**Files:** create `ThermalInput`, `PuSterilityRule`, `CoolingInput`, `RapidCoolingRule`; tests `PuSterilityRuleTest`, `RapidCoolingRuleTest`.

**Interfaces:** consume `Rule<I>`, `RuleResult`, `Flag`, `Severity`, `RuleParams`, `TempReading`; produce the rules per the definitions above (`code()` returns the rule code).

- [ ] **Step 1: Write failing tests.** `PuSterilityRuleTest` (ref 60, z 10, target 100): constant 70 °C for 10 min → `pu` 100.00 and `KILL_STEP_VERIFIED`; constant 60 °C for 30 min → 30.00 and `UNDER_PROCESSED_HOLD`; 60 °C at t0 and 70 °C at +10 min → 55.00 (trapezoid); `maxPu` 150 with `pu` 200 → both `KILL_STEP_VERIFIED` and `OVER_PROCESSED_QUALITY_LOSS`; `pu` exactly equal to `targetPu` → verified; one reading → `pu` 0.00 and under-processed; out-of-order or equal times, null reading, `zC` 0, `maxPu` below `targetPu`, missing param → `IllegalArgumentException`. `RapidCoolingRuleTest` (hot 60, mid 21, cold 5, 120 / 240 min): readings 70 °C at 0, 21 °C at 100 min, 5 °C at 300 min, `asOf` 300 → stage1 100.0, stage2 200.0, `COOLING_ON_TRACK`; stage 1 takes 130 min → breach; stage 1 fine but stage 2 takes 250 min → breach; still above `midC` with `asOf` at 150 min → breach (open interval); above `midC` with `asOf` at 100 min → on track; reached mid at 100 min and `asOf` 200 with no cold reading yet → on track (stage 2 open, 100 min); exactly 120 min is not a breach; no reading at or above `hotC`, `asOf` before the last reading, null `asOf`, `hotC <= midC` → `IllegalArgumentException`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=PuSterilityRuleTest,RapidCoolingRuleTest` in `fms-backend` → FAIL. **Step 3: Implement.** **Step 4: Run** with `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "pasteurization and rapid cooling rules"`.

### Task 2: Freezing and frying-oil rules

**Files:** create `FreezingInput`, `FreezingTimeRule`, `FryingOilInput`, `FryingOilRule`; tests `FreezingTimeRuleTest`, `FryingOilRuleTest`.

- [ ] **Step 1: Write failing tests.** `FreezingTimeRuleTest` (params: freezingPointC -1, targetCoreC -18, density 1000, latent 250000, conductivity 1.1, film 20, shapeP 0.5, shapeR 0.125, slowFactor 1.25; input thickness 0.05, air -30): `estimatedHours` equals the Plank formula computed in the test (±0.001, about 3.674); `actualHours` 4.0 with core -19 → no flags; `actualHours` 5.0 (> 3.674 × 1.25) → `SLOW_FREEZE_ICE_CRYSTAL_RISK`; core -17 → `CORE_TEMP_NOT_REACHED`; core exactly -18 → reached; doubling the thickness more than doubles the estimate; air temperature at or above the freezing point, thickness <= 0, negative hours, missing or non-positive param, `slowFactor` below 1 → `IllegalArgumentException`. `FryingOilRuleTest` (filter TPM 18 / FFA 1.5, discard TPM 24 / FFA 2.5, `maxHours` 40, `maxBatches` 30): all low → no flags; TPM 18 → filter; FFA 1.5 → filter; hours 40 → filter; batches 30 → filter; TPM 24 → discard only; FFA 2.5 with TPM 18 → discard only (no filter flag); optional limits absent → hours and batches ignored; negative values, filter above discard, missing param → `IllegalArgumentException`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=FreezingTimeRuleTest,FryingOilRuleTest` → FAIL. **Step 3: Implement.** **Step 4: Run** with `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "freezing time and frying oil rules"`.

### Task 3: Brine, seasoning and Pearson rules

**Files:** create `BrineInput`, `BrineRule`, `SeasoningInput`, `SeasoningRatioRule`, `PearsonInput`, `PearsonStandardizationRule`; tests `BrineRuleTest`, `SeasoningRatioRuleTest`, `PearsonStandardizationRuleTest`.

- [ ] **Step 1: Write failing tests.** `BrineRuleTest` (saltMin 2.0, nitriteMax 150): salt 2, water 90, product water 8 → `finalSaltPct` 2.000 → no flags (edge equal to min); salt 1.9, water 90, pw 8 → under-salted; nitrite 150 → fine, 151 → `NITRITE_LIMIT_EXCEEDED`; nitrite null → no nitrite check and `nitriteMaxPpm` not required; nitrite given but param missing → `IllegalArgumentException`; total mass 0, negative masses → `IllegalArgumentException`. `SeasoningRatioRuleTest` (min 8, max 12, clumping 15): 10 g/kg → none; 7.99 → under; 12 → none (edge); 12.01 → over; 15.01 → over and `CLUMPING_RISK`; exactly 15 → over only; `baseKg` 0, negative seasoning, `min > max`, `max > clumping` → `IllegalArgumentException`. `PearsonStandardizationRuleTest`: low 3.0, high 33.0, target 12.0, batch 100 → highKg 30.000, lowKg 70.000, `DOSING_ADJUSTED`; target equal to low → highKg 0; target equal to high → lowKg 0; target 40 or 2 → `OUT_OF_CORRECTION_RANGE` and no mass metrics; `lowPct >= highPct`, batch 0 → `IllegalArgumentException`; empty params map accepted.
- [ ] **Step 2: Run** `./mvnw test -Dtest=BrineRuleTest,SeasoningRatioRuleTest,PearsonStandardizationRuleTest` → FAIL. **Step 3: Implement.** **Step 4: Run** with `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "brine, seasoning and Pearson rules"`.

### Task 4: Fermentation rule

**Files:** create `FermentReading`, `FermentInput`, `FermentationRule`; test `FermentationRuleTest`.

- [ ] **Step 1: Write failing tests** (params: targetTempC 30, tempToleranceC 2, lagHours 6, activeBrixDropPerHour 0.2, targetPh 4.4, overAcidPh 3.6, harvestStartHours 48, harvestEndHours 96, anomalyBrixRise 0.3, anomalyPhRise 0.2). Cases: early lag (first reading only, 3 h elapsed, pH 6.0, temp 30) → `STAGE_LAG` and no other stage flag; active (brix 10.0 → 9.0 over 2 h = 0.5/h, pH 5.0) → `STAGE_ACTIVE`; conditioning (rate 0.05/h, pH 4.3) → `STAGE_CONDITIONING`; stuck (elapsed 20 h, rate 0, pH 5.5) → `STUCK_FERMENTATION`; exactly at `lagHours` still lag, just after is stuck; rate exactly `activeBrixDropPerHour` → active; harvest open (pH 4.3, elapsed 60 h) → `HARVEST_WINDOW_OPEN`; pH reached but elapsed 40 h → no harvest flag; elapsed 100 h → `HARVEST_WINDOW_MISSED`; temp 32.5 → `TEMP_DRIFT_WARM`; 32.0 → no flag (edge); 27.5 → `TEMP_DRIFT_COOL`; pH 3.5 → `OVER_ACIDIFICATION_RISK`; brix rising 0.4 between readings → `CONTAMINATION_OR_ANOMALY`; pH rising 0.3 → anomaly; rise of exactly the limit → no anomaly; exactly one stage flag per result in every case; metrics present (`brixDropRatePerHour` absent with one reading); out-of-order or equal times, `asOf` before last reading, null field in a reading, empty list, missing param, `overAcidPh >= targetPh`, `harvestStartHours > harvestEndHours` → `IllegalArgumentException`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=FermentationRuleTest` → FAIL. **Step 3: Implement.** **Step 4: Run** with `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "fermentation rule"`.

### Task 4b: CIP verification rule

**Files:** create `CipStep`, `CipInput`, `CipVerifyRule`; test `CipVerifyRuleTest`.

- [ ] **Step 1: Write failing tests** (params: washMin 10 min / 60 °C / conc 0.5–2.0 %, rinseMin 5 min, sanitizeMin 5 min / 80 °C / conc 100–200 ppm expressed in the same percent field as 0.01–0.02, minFlow 20 L/min — use the numbers you choose, stated in the test): a full good cycle → `CIP_VERIFIED` and `failedChecks` 0; wash 9 minutes → failed; wash 59 °C → failed; wash concentration below or above range → failed; sanitize temperature or concentration out of range → failed; rinse flow 19 → failed; missing `RINSE` stage → failed and the steps text names it; each boundary value exactly at its limit passes; lower-case stage names accepted; duplicate stage → `IllegalArgumentException`; unknown stage name, null step, null field, negative number, missing param → `IllegalArgumentException`; several failures count correctly in `failedChecks`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=CipVerifyRuleTest` → FAIL. **Step 3: Implement.** **Step 4: Run** with `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "CIP verification rule"`.

### Task 5: Profile validation for the new rules

**Files:** modify `engine/profile/ProfileParamValidator.java`; extend `ProfileParamValidatorTest`.

**Interfaces:** `validate(ruleCode, params)` knows all nine new codes: required numbers exactly as in the definitions above (optional ones as optional numbers), positive/non-negative ranges, and ordering constraints (`hotC > midC > coldC`; `filter <= discard`; `min <= max <= clumping`; `overAcidPh < targetPh`; `harvestStartHours <= harvestEndHours`; `maxPu >= targetPu`; `slowFactor >= 1`; `washConcMinPct <= washConcMaxPct`, `sanitizeConcMinPct <= sanitizeConcMaxPct`). `PEARSON_STANDARDIZATION` has no required keys. `BRINE` requires only `saltMinPct` (`nitriteMaxPpm` optional number).

- [ ] **Step 1: Write failing tests**: for each new code a valid map passes; a missing required key names it; a wrong-typed value is rejected; each ordering and range rule rejects a violating map (one test per rule family, several assertions each); existing validator tests stay green.
- [ ] **Step 2: Run** `./mvnw test -Dtest=ProfileParamValidatorTest` → FAIL. **Step 3: Implement** (extend the existing maps and add an ordering section). **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "validate process rule profiles"`.

### Task 6: Process module: registry, run and read-back

**Files:** create `engine/trace/CalculationTraceReader.java`, `engine/trace/JdbcCalculationTraceReader.java`, `process/RuleRegistry.java`, `process/ProcessCheckService.java`, `process/ProcessController.java`, `process/ProcessDtos.java`, `db/migration/V46__process_check_permission.sql`; tests `RuleRegistryTest`, `ProcessCheckServiceUnitTest`, `ProcessApiIT`; modify `StandaloneArchitectureTest`.

**Interfaces:**
- Produces:
  - `engine/trace`: `interface CalculationTraceReader { record TraceView(UUID id, String ruleCode, UUID profileId, int profileVersion, String subjectType, UUID subjectId, String inputsJson, String metricsJson, String flagsJson, Instant deviceTime, Instant serverReceivedAt) { } List<TraceView> forSubject(UUID factoryId, String subjectType, UUID subjectId, int limit); }` (newest first, `limit` clamped to 1..100) with a JDBC implementation over `engine.calculation_trace`.
  - `RuleRegistry`: `Optional<Binding> find(String ruleCode)`, `Set<String> codes()`, `record Binding(Rule<?> rule, Class<?> inputType)`; registers exactly the nine new rules (the intake and pack-out rules keep their own flows).
  - `ProcessCheckService.run(UUID factoryId, String ruleCode, UUID itemId, String subjectType, UUID subjectId, Instant deviceTime, Map<String, Object> input, UUID by): CheckResult(UUID traceId, Map<String, Object> metrics, List<FlagView> flags, boolean blocking)`; `FlagView(String code, String severity)`. Errors: unknown code → `BusinessRuleException("UNKNOWN_RULE")`; `subjectType` not one of `WORK_ORDER`, `LOT`, `EQUIPMENT`, `WAREHOUSE`, `BATCH` or null `subjectId` → `BusinessRuleException("SUBJECT_INVALID")`; input that cannot be converted to the rule's input record → `BusinessRuleException("INPUT_INVALID")`; no active profile → `BusinessRuleException("PROFILE_MISSING")`; rule rejects input → `BusinessRuleException("RULE_INPUT_INVALID")`; subject is a reference only (existence is not checked: the process module has no tables).
  - Endpoints: `POST /api/v1/process/rule-checks` body `{factoryId, ruleCode, itemId?, subjectType, subjectId, deviceTime, input}` (`PROCESS_CHECK`, `ScopeGuard.can`, factory out of scope → 404, `Idempotency-Key` required, fingerprint is the whole body); `GET /api/v1/process/rule-checks?factoryId=&subjectType=&subjectId=&limit=` (`PROCESS_VIEW`, same scope rule); `GET /api/v1/process/rules` (`PROCESS_VIEW`) lists the registered codes.
  - `V46`: permissions `PROCESS_CHECK` (`SUPER_ADMIN`, `FACTORY_MANAGER`) and `PROCESS_VIEW` (`SUPER_ADMIN`, `FACTORY_MANAGER`, `VIEWER`).
  - ArchUnit: `com.pms.process..` must not depend on `wo`, `procurement`, `qc`, `inventory`, `packing`, `compliance`, `coldchain`, `trace`, `org`, `iam`; nothing outside `com.pms.process..` depends on it.

- [ ] **Step 1: Write failing tests.** `RuleRegistryTest`: exactly the nine codes are registered; every binding's `rule.code()` equals its key; every input type is a public record (so Jackson can build it). `ProcessCheckServiceUnitTest` (in-memory profile repo, in-memory trace list, `JsonMapper`): a `BRINE` run with a profile and a JSON-shaped map `{saltMassKg: 1.9, waterMassKg: 90, productWaterMassKg: 8}` returns `UNDER_SALTED_SPOILAGE_RISK` with `blocking` true and writes one trace whose subject type and id are the given ones; a `PU_STERILITY` run converts an input whose readings carry ISO-8601 time strings and number values; unknown code → `UNKNOWN_RULE`; bad subject type → `SUBJECT_INVALID`; input with a wrong shape (a string where a number is needed) → `INPUT_INVALID`; no profile → `PROFILE_MISSING`; the rule rejecting the input (zero total mass) → `RULE_INPUT_INVALID`; an item-specific profile wins over a factory-wide one; `PEARSON_STANDARDIZATION` runs with an empty-params profile. `ProcessApiIT` (Docker): 403 without `PROCESS_CHECK`, 404 for an out-of-scope factory, 400 for a missing `ruleCode`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=RuleRegistryTest,ProcessCheckServiceUnitTest` → FAIL. **Step 3: Implement** (JSON to input via `JsonMapper.convertValue(map, binding.inputType())`; unchecked rule call through a small generic helper). **Step 4: Run** unit tests, `StandaloneArchitectureTest`, `MigrationFilesTest` and the full non-Docker suite `./mvnw test "-Dtest=!*IT,!SsccTest"` → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "process rule checks endpoint"`.

### Task 7: Seed doc and verification

**Files:** modify `docs/domain/seed-profiles.md`.

**Interfaces:** documents one example profile (marked as example values, not legal limits) for each of the nine rules and the call sequence: approve a profile (`POST /api/v1/engine/profiles`), run `POST /api/v1/process/rule-checks`, read back with `GET /api/v1/process/rule-checks`. Notes that results are advisory in this plan.

- [ ] **Step 1: Add the section.**
- [ ] **Step 2: Final verification**: `./mvnw test "-Dtest=!*IT,!SsccTest"` → all pass; `./mvnw -q test-compile` → no errors; if Docker is available run `./mvnw test -Dtest=ProcessApiIT` → pass, otherwise record "not run".
- [ ] **Step 3: Commit** `git add -A docs fms-backend && git commit -m "document process rules"`.

---

## Self-Review Notes

- Spec coverage: pasteurization PU/F0 (T1), rapid cooling danger-zone timer (T1), freezing time (T2), frying oil TPM/FFA (T2), brine and nitrite caps (T3), seasoning ratio (T3), Pearson standardization (T3), fermentation kinetics with all ten flags (T4), CIP verification (T4b), versioned profiles for all (T5), traced execution and read-back (T6). Cold-chain extras (door/defrost/compressor), OEE, mass-balance/shrinkage, loss cost, binding to work-order steps, drying/Baker's/moisture (already built): not in this plan.
- Type check: the input record names and rule codes above are used identically in the tests, the registry, the validator and the docs.
- Known gaps carried: rules do not block; `RAPID_COOLING` uses reading times without interpolation (conservative); `FREEZING_TIME` is Plank's approximation for a slab with a single freezing point; `FERMENTATION` needs brix, pH and temperature in every reading; the `process` module cannot verify that a subject exists.
