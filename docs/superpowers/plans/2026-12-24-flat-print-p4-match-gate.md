# Flat Print P4: Match Gate and Pack & Release Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A finished lot packed in the wrong printed packaging cannot be released, and the Lot page gets a Pack & release tab (packaging match, net weight, MAP, QA release).

**Architecture:** A pure engine rule `PACKAGING_MATCH` compares the art on the line with the art pinned on the packing work order. `packaging` supplies the facts through a new `platform.packaging.PackMatchPort`; `packing` runs the rule, stores it as a third pack check, and blocks release through the existing `LotReleaseBlocker`. Web adds `features/packing`.

**Tech Stack:** Java 21, Spring Boot, Postgres, Flyway, JUnit + Testcontainers; React 19, MUI 9, TanStack Query, vitest.

**Spec:** `docs/superpowers/specs/2026-12-19-flat-print-packaging-design.md` (part 5), and `docs/superpowers/specs/2026-12-18-food-screens-web-design.md` (Pack & release tab, item 5 QA release eligibility).

## Global Constraints

- Factory-only operational UI. No e-commerce, no regulator submission.
- Next migration is `V51`. Migrations are append-only.
- No ArchUnit exceptions. `packing` and `packaging` talk only through `platform.packaging`. Only `packing` touches `pack.*`.
- A pack proof never shows another plant's address; a user never sees a plant outside their scope except its plant code.
- Flag codes, exact: `PACKAGING_MATCH_VERIFIED` (INFO), `PACKAGING_MISMATCH_BLOCK` (BLOCK), reasons (BLOCK) `NO_SPEC_PINNED`, `NO_ART_RECORDED`, `LOT_NOT_ISSUED_TO_WO`, `FLAVOR_MISMATCH`, `PACK_SIZE_MISMATCH`, `MARKET_MISMATCH`, `PLANT_MISMATCH`, `SPEC_VERSION_OLD`.
- The match is mandatory for any produced lot of an item with a packaging spec. Items with no spec behave exactly as before.
- Backend ITs run with `./mvnw test -Dtest=ClassIT` (there is no failsafe plugin). Web: `npm run build` type-checks; vitest does not.
- New ITs need `@Import(com.sbn.support.TestDecoderConfig.class)` and `@AutoConfigureMockMvc`.

## Decisions taken here (the spec is silent or loose)

1. The check covers the scanned rolls **and** every printed roll still issued to the lot's packing work orders. One good scan cannot hide a wrong roll.
2. A scanned roll the work order was never issued blocks.
3. A finished good that was bought in (no producing work order) needs no match.
4. A packing run released without a pin (before the spec existed) is compared with the item's approved spec when there is exactly one; otherwise `NO_SPEC_PINNED`. There is no override.
5. A pass goes stale when more output goes into the lot or more packaging is issued to its work orders.
6. "Side by side" shows the art facts (brand, flavor, pack, market, version, plant) for expected and loaded, plus the press proof of the expected art only.
7. The film lot page at another plant stays as it is; the gate reads art on the server.

## Review Focus

- Output into an already-checked lot, or a new roll issued after a pass: release is blocked until a new check.
- Spec retired or superseded after the work order was released: the check is still required and still compares with the pinned version.
- Two packing work orders output one lot with different pins: a roll matching either passes; one matching neither blocks.
- A lot number typed with spaces or in another case than recorded, or a number that exists on two packaging items: a clear refusal, never a silent pick.
- A user of a factory that does not hold the lot: not found, on the check, the view and the eligibility read.

---

### Task 1: The rule

**Files:**
- Create: `fms-backend/src/main/java/com/sbn/engine/rules/PackagingMatchRule.java`, `PackagingMatchInput.java`
- Modify: `docs/domain/food-factory-formulas-and-process-rules.md` (rule and flag names)
- Test: `fms-backend/src/test/java/com/sbn/engine/rules/PackagingMatchRuleTest.java`

**Interfaces — Produces:**
- `record PackArt(String specId, String specVersionId, String brand, String flavorCode, String itemId, String market, String plantCode)`
- `record LoadedArt(String lotNo, PackArt art /* null: none recorded */, boolean issued)`
- `record PackagingMatchInput(List<PackArt> expected, List<LoadedArt> loaded)`
- `PackagingMatchRule implements Rule<PackagingMatchInput>`, `code()` = `"PACKAGING_MATCH"`, ignores params, metric `lotsChecked`.

- [ ] **Step 1: Write the failing tests**, one behaviour each: `sameArtVerifies` (flags exactly `PACKAGING_MATCH_VERIFIED`); `eachDifferenceHasItsReason` (parameterized: brand→`FLAVOR_MISMATCH`, flavor→`FLAVOR_MISMATCH`, item→`PACK_SIZE_MISMATCH`, market→`MARKET_MISMATCH`, plant→`PLANT_MISMATCH`, same spec other version→`SPEC_VERSION_OLD`); `severalDifferencesAreAllReportedOnce`; `noArtAndNotIssuedBlock`; `noExpectedArtIsNoSpecPinned`; `matchingAnyOfTwoPinsVerifies`; `nothingLoadedIsRejected` (`IllegalArgumentException`). Every mismatch also carries `PACKAGING_MISMATCH_BLOCK`.
- [ ] **Step 2:** `./mvnw test -Dtest=PackagingMatchRuleTest` → compilation failure.
- [ ] **Step 3: Implement.** A loaded roll passes if it equals any expected on all of brand, flavor, item, market, plant and version; otherwise report its differences against the first expected with the same `specId`, else the first. Reasons deduplicated, in the Global Constraints order.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5:** Commit `engine: packaging match rule`.

### Task 2: The facts, from packaging

**Files:**
- Create: `platform/packaging/PackMatchPort.java`, `packaging/JdbcPackMatchPort.java`
- Modify: `platform/packaging/WorkOrderHeaderPort.java`, `wo/JdbcWorkOrderHeaderPort.java`
- Test: `fms-backend/src/test/java/com/sbn/packaging/PackMatchPortIT.java` (fixtures from `ConversionWorkOrderIT` / `PackagingFixtures`)

**Interfaces — Produces:**
- `WorkOrderHeaderPort`: `List<UUID> producingWorkOrders(UUID lotId)`; `Set<UUID> netIssuedLots(UUID woId)` (ISSUE minus RETURN above zero); `Optional<Instant> lastLineChange(UUID lotId)` (newest OUTPUT of the lot, or ISSUE to a producing work order).
- `PackMatchPort`:
  - `record Art(UUID specId, UUID specVersionId, int versionNo, String brand, String flavorCode, UUID itemId, String itemCode, String market, String plantCode, boolean sample)`
  - `record Roll(UUID lotId, String lotNo, Art art, boolean issued)`
  - `record Facts(List<Art> expected, List<Roll> loaded)`
  - `boolean required(UUID lotId)`; `boolean requiredAtOutput(UUID itemId, UUID woId)`
  - `Facts facts(UUID lotId, List<UUID> scannedIds, List<String> scannedNos)`
  - `Optional<Instant> lastLineChange(UUID lotId)`

**Behaviour:** `required` = the lot has a producing work order and (one of them has a `PACKING` pin or the item has an `ACTIVE` spec). `requiredAtOutput` = the work order has a `PACKING` pin or the item has an `ACTIVE` spec. `expected` = the distinct pins' art; with no pin, the item's `ACTIVE` spec if exactly one, else empty. `loaded` = scanned lots plus issued lots that are packaging (the lot has a `lot_spec`, or its item is the `packaging_item_id` of an expected spec), one entry per lot. `scannedNos` are trimmed and looked up among the expected specs' packaging items; none → `PACKAGING_LOT_UNKNOWN`, two → `PACKAGING_LOT_AMBIGUOUS` (both 422). Unknown id → `PACKAGING_LOT_UNKNOWN`.

- [ ] **Step 1: Failing tests:** `requiredOnlyForProducedLotsOfSpecItems`; `staysRequiredAfterTheSpecIsRetired`; `expectedComesFromThePinNotTheNewerVersion`; `withoutAPinTheOnlyActiveSpecIsExpectedAndTwoGiveNone`; `loadedHoldsScannedAndStillIssuedPrintedRolls` (a returned roll and a glue lot are absent); `unknownAndAmbiguousLotNumbersAreRefused`; `lastLineChangeMovesWithOutputAndIssue`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** `./mvnw test -Dtest=PackMatchPortIT,StandaloneArchitectureTest,PackingOwnershipTest` → PASS. **Step 5:** Commit `packaging: facts for the match gate`.

### Task 3: The check and its view

**Files:**
- Create: `db/migration/V51__packaging_match_check.sql` (`pack.pack_check.check_type` to `varchar(20)`, constraint adds `PACKAGING_MATCH`), `packing/PackagingMatchService.java`, `packing/PackagingMatchDtos.java`, `engine/profile/BuiltInProfiles.java`
- Modify: `packing/PackingController.java`, `packing/PackCheckService.java`
- Test: `fms-backend/src/test/java/com/sbn/packaging/PackagingMatchIT.java`

**Interfaces:**
- Consumes: Task 1 rule, Task 2 port.
- Produces: `UUID BuiltInProfiles.ensure(UUID factoryId, String ruleCode, LocalDate today)` — the factory's active profile of that rule, else a new `ACTIVE` one with `{}` params (concurrent creation resolves to one).
- `POST /api/v1/packing/lots/{lotId}/checks/packaging-match` (`PACK_CHECK`, `Idempotency-Key`) body `{factoryId, packagingLotIds[], packagingLotNos[], deviceTime}` → 201 `PackCheckResponse`, `checkType` `PACKAGING_MATCH`. Same lot, factory and status rules as net weight. `PACKAGING_MATCH_NOT_REQUIRED` (422) when `required` is false; `RULE_INPUT_INVALID` when nothing is loaded.
- `GET /api/v1/packing/lots/{lotId}/packaging-match?factoryId=` (`QC_VIEW` or `PACK_CHECK`) → `{required, expected: Art[], issued: Roll[], last: {id, createdAt, flagCodes, blocking, stale, loaded: Roll[]} | null}`; `last.loaded` is read from the trace inputs.

- [ ] **Step 1: Failing tests:** `aMatchingRollIsVerifiedAndTraced`; `aWrongPlantRollBlocksWithItsReason`; `aWrongIssuedRollBlocksEvenWhenAGoodOneIsScanned`; `theViewShowsExpectedIssuedAndTheLastCheck`; `refusedForAnItemWithNoSpec`; `notFoundForAnotherFactory` (check and view); `aRetriedCheckIsStoredOnce`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** `./mvnw test -Dtest=PackagingMatchIT,StandaloneArchitectureTest` → PASS. **Step 5:** Commit `packing: packaging match check`.

### Task 4: The gate

**Files:**
- Modify: `platform/compliance/OutputReleaseGate.java`, `wo/WorkOrderExecutionService.java`, `packing/PlatformReleasePolicy.java`, `packing/ReleasePolicy.java`, `packing/PackCheckReleaseBlocker.java`, `packing/QaReleaseService.java`, `qc/InspectionService.java` (its `awaitsQaRelease` asks `appliesToLot`, or a QC pass would free the lot), `packing/PackCheckReleaseBlockerUnitTest`
- Create: `packaging/PackagingOutputGate.java`
- Test: `PackagingMatchIT`, existing `packing` and `wo` tests

**Interfaces — Produces:**
- `OutputReleaseGate`: `default String initialLotStatus(UUID itemId, UUID woId) { return initialLotStatus(itemId); }`, `default boolean appliesToLot(UUID itemId, UUID lotId) { return "QUARANTINE".equals(initialLotStatus(itemId)); }`. There are now two gates: callers ask all of them; any `QUARANTINE` / `true` wins.
- `ReleasePolicy.qaReleaseApplies(UUID itemId, UUID lotId)`.

**Behaviour:** output of a lot needing a match starts `QUARANTINE`. While `required(lotId)`: the blocker refuses when there is no `PACKAGING_MATCH`, the latest is blocking, or it is older than `lastLineChange`; QA release refuses the same three (`PACK_CHECK_REQUIRED`, `BLOCKING_PACK_CHECK`, `PACK_CHECK_STALE`) and applies the four-eyes rule to it.

- [ ] **Step 1: Failing tests:** `outputOfASpecItemWaitsInQuarantineEvenWithoutAQaFlag`; `releaseIsRefusedWithoutAMatchAndAllowedAfterAPassByAnotherPerson`; `theQcRouteCannotReleaseItEither`; `aPassGoesStaleAfterMoreOutput` and `...AfterAnotherRollIsIssued`; `stillGatedAfterTheSpecIsRetired`; `anItemWithNoSpecOutputsAvailableAsBefore`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** `./mvnw clean test` → BUILD SUCCESS. Existing tests that output a spec item as available must be updated only where this gate is the reason; name each in the commit message. **Step 5:** Commit `packing: a lot cannot be released without a passing packaging match`.

### Task 5: QA release eligibility

**Files:**
- Modify: `packing/QaReleaseService.java`, `packing/PackingController.java`, `packing/PackingDtos.java`, `packing/LotReleaser.java` if the blockers are reached through it
- Test: `PackagingMatchIT`

**Interfaces — Produces:** `GET /api/v1/packing/lots/{lotId}/qa-release/eligibility?factoryId=` (`QA_RELEASE`) → `{blockers: [{code, message}]}`. Release and dry run share one list of checks; release throws the first, the dry run returns all. Reasons from other modules' `LotReleaseBlocker`s have code `RELEASE_BLOCKED`. The note length is not a blocker.

- [ ] **Step 1: Failing tests:** `listsEveryReasonAtOnce` (no match, no MAP, open inspection); `emptyWhenReleaseWouldSucceed`; `theReleaseErrorCodesAreUnchanged`.
- [ ] **Step 2–4:** fail, implement, `./mvnw test -Dtest=PackagingMatchIT,*QaRelease*IT,*Packing*IT` → PASS. **Step 5:** Commit `packing: list why a lot cannot be released`.

### Task 6: Web — Pack & release tab, net weight and MAP

**Files:**
- Create: `fms-web/src/features/packing/{api,hooks,types}.ts`, `PackReleaseTab.tsx`, `NetWeightForm.tsx`, `MapForm.tsx`
- Modify: `features/lots/LotDetailPage.tsx`, `components/flags/flagLabels.ts`
- Test: `features/packing/PackReleaseTab.test.tsx`, `LotDetailPage.test.tsx`

**Interfaces — Produces:** `packingApi.netWeight(lotId, body, key)`, `.map(lotId, body, key)`; `PackReleaseTab({ lot })`. The factory is the lot's stock factories within the user's scope; a picker only when more than one.

- [ ] **Step 1: Failing tests:** `tabOnlyWithPackCheckOrQaRelease`; `asksForAFactoryOnlyWhenTheLotIsInTwo`; `recordsSampleWeights` (comma or newline separated; a non-number blocks Save); `recordsMapWithSealResult`; `showsResultFlagsAndMetrics`; `showsTheServerRefusal`; `aRetryReusesTheIdempotencyKey`.
- [ ] **Step 2–4:** fail, implement, `npx vitest run src/features/packing src/features/lots && npx eslint . && npm run build` → PASS. **Step 5:** Commit `web: pack and release tab, net weight and MAP`.

### Task 7: Web — packaging match and QA release

**Files:**
- Create: `features/packing/PackagingMatchCard.tsx`, `QaReleaseCard.tsx`
- Modify: `features/packing/{api,hooks,types}.ts`, `PackReleaseTab.tsx`
- Test: `PackagingMatchCard.test.tsx`, `QaReleaseCard.test.tsx`

**Interfaces:**
- Consumes: Task 3 and 5 endpoints; `SpecProofPanel({specId, versionNo, factoryId})`.
- Produces: `packingApi.match.get(lotId, factoryId)`, `.match.check(lotId, body, key)`, `.qa.eligibility(lotId, factoryId)`, `.qa.release(lotId, body, key)`.

**Behaviour:** hidden when `required` is false. Issued rolls are listed; a scan field adds lot numbers (Enter adds, duplicates ignored). Expected and loaded side by side, differing facts marked, flag chips, "Out of date" when `stale`. The expected press proof only with `PACKAGING_VIEW`. QA release button needs `QA_RELEASE`, a note of 10+ characters and an empty blocker list; blockers are listed.

- [ ] **Step 1: Failing tests:** `hiddenForALotWithoutASpec`; `checksTheScannedNumbers`; `marksTheDifferingPlant`; `saysAPassIsOutOfDate`; `releaseDisabledWhileBlockersRemain`; `releasesWithANote`; `aBlockerThatAppearsOnSubmitIsShown`.
- [ ] **Step 2–4:** as Task 6, then `npx vitest run` whole. **Step 5:** Commit `web: packaging match and QA release on the lot page`.

## Closing checks

- [ ] `./mvnw clean test` → BUILD SUCCESS.
- [ ] `npx vitest run && npx eslint . && npm run build` → all pass.
- [ ] If a login is available: release a packing run, output, fail the match with a wrong roll, pass it, release.

Not in this plan: P5 dossier, dev seed of the 42 SKUs, mobile scanning screen.

## Changed after the branch review

- A scanned lot number is looked up among every item any spec prints on, not only the expected one, so another product's film is recorded as a block. A number on two of them is refused.
- A check needs at least one scanned roll (`PACKAGING_SCAN_REQUIRED`).
- A check is out of date when the count of outputs and issues has grown since it was made (`pack.pack_check_line`), not by comparing times.
- Any item with packaging art must be lot tracked before its work order is released.

