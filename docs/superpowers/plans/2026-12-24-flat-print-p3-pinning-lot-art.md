# Flat Print P3: Spec Pinning, Packaging Lot Art, Conversion Run Screen — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A work order remembers which approved art it was released with, a packaging lot remembers which art is printed on it, and the floor can see both.

**Architecture:** The `packaging` module owns two new tables (`wo_spec_pin`, `lot_spec`). `wo` and `packaging` talk only through two new seams in `platform.packaging`: `wo` calls `WorkOrderPackagingPort` at release and at output, and `packaging` reads work-order headers through `WorkOrderHeaderPort`. Printed packaging made in-house is an ordinary work order whose output is a `PACKAGING` item.

**Tech Stack:** Java 21, Spring Boot modular monolith, JdbcTemplate, Flyway, Postgres (Testcontainers); React 19, MUI 9, TanStack Query, vitest.

**Spec:** `docs/superpowers/specs/2026-12-19-flat-print-packaging-design.md` (parts 4 and "Screens")

## Global Constraints

- Factory-only operational UI. No e-commerce or storefront surface; no BPOM, OSS, SIHALAL or e-Reg filing.
- Append-only Flyway migrations; this plan adds `V50__packaging_pins.sql` only.
- No ArchUnit exceptions: `wo` never imports `com.sbn.packaging`, `packaging` never imports `com.sbn.wo`.
- No foreign keys across modules; references are plain uuids.
- A proof never shows another plant's address; Domestic-only marks never appear on Export (both already enforced by the proof; do not bypass it).
- The server is the authority. The web draws what it is given and never picks a spec version itself.
- Backend ITs run with `./mvnw test -Dtest=<ClassIT>` from `fms-backend` (there is no failsafe plugin). After a rebase or merge that renames migrations, run `./mvnw clean` first.
- Web: `npx vitest run`, `npx eslint .`, `npm run build` from `fms-web`.

## Decisions this plan makes (the design does not say)

1. **Two markets, one product.** When the output item has `ACTIVE` specs for more than one market, release asks which market. With one, it is taken without asking.
2. **Release is refused** when (a) the output is printed packaging that a spec names but no version is `ACTIVE`, or (b) there is something to pin and the plant has no `ACTIVE` print profile. A finished good whose spec is still a draft releases with no pin.
3. **Printed-for plant.** A conversion run prints for its own factory unless the releaser picks another plant with an `ACTIVE` profile. A packing run is always its own factory.
4. **One packaging item, one product.** A `PACKAGING` item may be named by specs of one finished good only (its markets).
5. **Set the printed-packaging item later.** New endpoint and control; today it can only be set when the spec is created.
6. **QA records supplier art** on the lot page with the existing `QA_RELEASE` permission. A supplier record can be corrected (audited); an in-house record cannot.
7. **Who may see.** `V50` grants `PACKAGING_VIEW` to every role that has `WO_VIEW` or `QA_RELEASE`.

8. **Art replaced during a run.** The work order keeps the pinned version. The run page warns that it is no longer the active one, and the proof keeps its "not for press" mark, so nobody prints old art without noticing.

## Review Focus

- The spec is superseded after release: the work order and its output lots keep the pinned version.
- The same lot number is output by two work orders with different art: the second output is refused, nothing is posted.
- A retried output (same idempotency key) leaves one `lot_spec` row.
- Release fails after the pin step (reservation or update error): no pin remains.
- A user scoped to another factory asks for a work order's or lot's art: not found, never a hint.

---

### Task 1: Printed packaging can be manufactured

**Files:**
- Modify: `fms-backend/src/main/java/com/sbn/{bom/BomService,routing/RoutingService,wo/WorkOrderService,wo/ProductionPlanService}.java`
- Modify: `fms-web/src/features/{bom/BomEditorDialog,routing/RoutingEditorDialog,wo/WorkOrderFormDialog,planning/ProductionPlanListPage}.tsx`
- Create: `fms-backend/src/test/java/com/sbn/packaging/ConversionWorkOrderIT.java`
- Test: the existing `*.test.tsx` next to each web file

**Interfaces:** Produces: `MANUFACTURED_KINDS` = `FINISHED_GOOD, SEMI_FINISHED, PACKAGING` in all four services.

- [ ] **Step 1: Failing IT** `aPrintedPackagingItemCanHaveABomRoutingPlanAndWorkOrder`: through the API, create and approve a BOM and a routing for a `PACKAGING` item, add it to a production plan, create and release a work order. Every call is 2xx. Add `aRawMaterialStillCannotBeProduced` (422 on work order create).
- [ ] **Step 2: Failing web tests:** each of the four item dropdowns offers a `PACKAGING` item and not a `RAW_MATERIAL` one.
- [ ] **Step 3: Run and see them fail.** Expected: 4xx on the BOM; the option is missing.
- [ ] **Step 4: Widen the four sets and four filters.** Update the four error messages to "only finished goods, semi-finished goods and packaging ...". Fix any existing test that pinned the old text.
- [ ] **Step 5: Run** the new IT, `BomApiIT`, `RoutingApiIT`, `WorkOrderApiIT`, `ProductionPlanApiIT`, and vitest. All pass.
- [ ] **Step 6: Commit** `wo, bom, routing, planning: printed packaging is a manufactured item`

### Task 2: Pin the spec at release

**Files:**
- Create: `fms-backend/src/main/resources/db/migration/V50__packaging_pins.sql`
- Create: `com/sbn/platform/packaging/{WorkOrderPackagingPort,WorkOrderHeaderPort}.java`
- Create: `com/sbn/packaging/WorkOrderPackagingService.java`, `com/sbn/wo/JdbcWorkOrderHeaderPort.java`
- Modify: `com/sbn/wo/{WorkOrderService,WorkOrderController}.java`, `com/sbn/packaging/{SpecService,SpecController,SpecDtos}.java`
- Test: `ConversionWorkOrderIT` (extend), `SpecLifecycleIT` (extend), `PackagingSchemaIT` (extend)

**Interfaces — Produces:**

```java
public interface WorkOrderPackagingPort {
    record Release(UUID woId, UUID factoryId, UUID itemId, String itemKind, boolean lotTracked,
                   String market, UUID printedForFactoryId, UUID releasedBy) { }
    void pinAtRelease(Release release);
    void recordOutputArt(UUID woId, UUID lotId);   // no-op in this task
}
public interface WorkOrderHeaderPort {
    record Header(UUID factoryId, UUID itemId, String status) { }
    Optional<Header> find(UUID woId);
}
```

- `POST /api/v1/work-orders/{id}/release` gains optional `market` and `printedForFactoryId`; `WorkOrderService.release(UUID, boolean, UUID, String, UUID)`. Fix every caller the compiler reports.
- `PUT /api/v1/packaging/specs/{id}/packaging-item` body `{"packagingItemId": uuid|null}` → `SpecDetail`; org-wide `PACKAGING_MANAGE`. Same checks now also on create.
- Tables: `packaging.wo_spec_pin(wo_id uuid pk, kind in ('CONVERSION','PACKING'), spec_id, spec_version_id, plant_factory_id, plant_code, pinned_by, pinned_at)`; `packaging.lot_spec(lot_id uuid pk, spec_version_id, plant_code, source in ('CONVERSION','SUPPLIER'), wo_id null, recorded_by, recorded_at)`. The migration also does the permission grant of decision 7.

Pin rule: `itemKind` `PACKAGING` → candidates are specs whose `packaging_item_id` is the item (kind `CONVERSION`); `FINISHED_GOOD` → specs whose `item_id` is the item (kind `PACKING`); other kinds → nothing. Error codes (all 422): `PACKAGING_SPEC_NOT_ACTIVE`, `PACKAGING_MARKET_REQUIRED` (details list the markets), `PACKAGING_MARKET_UNKNOWN`, `PLANT_PRINT_PROFILE_MISSING`, `PACKAGING_ITEM_NOT_LOT_TRACKED`, `PRINTED_FOR_NOT_ALLOWED`, `PACKAGING_ITEM_TAKEN`.

- [ ] **Step 1: Failing ITs** (each asserts status, code and the `wo_spec_pin` rows):
  - `releasePinsTheActiveVersionAndTheOwnPlantCode`
  - `aLaterApprovedVersionDoesNotMoveThePin`
  - `twoActiveMarketsMakeReleaseAskAndThePickedOneIsPinned`
  - `aConversionRunWithOnlyADraftSpecIsRefused` / `aFinishedGoodWithOnlyADraftSpecReleasesUnpinned`
  - `noActivePlantProfileRefusesTheRelease` (work order still `DRAFT`, no reservation)
  - `aConversionRunCanPrintForAnotherPlantButAPackingRunCannot`
  - `aPackagingItemNotLotTrackedIsRefused`
  - `aFailedReleaseLeavesNoPin`
  - in `SpecLifecycleIT`: `thePackagingItemCanBeSetLaterAndBelongsToOneProductOnly`, and a non-`PACKAGING` item is refused
- [ ] **Step 2: Run and see them fail** (`Found` 0 pin rows; 404 on the PUT).
- [ ] **Step 3: Implement.** Call `pinAtRelease` inside `release`, after the existing BOM and routing checks and before the status update, so the transaction covers both.
- [ ] **Step 4: Run** `ConversionWorkOrderIT,SpecLifecycleIT,PackagingSchemaIT,WorkOrderApiIT,WorkOrderPhase3c3IT,StandaloneArchitectureTest`. All pass.
- [ ] **Step 5: Commit** `packaging: pin the approved spec when a work order is released`

### Task 3: A packaging lot remembers its art

**Files:**
- Modify: `com/sbn/wo/WorkOrderExecutionService.java`, `com/sbn/packaging/WorkOrderPackagingService.java`
- Create: `com/sbn/packaging/{LotArtService,LotArtController,LotArtDtos}.java`
- Test: `ConversionWorkOrderIT` (extend), `com/sbn/packaging/LotArtIT.java`

**Interfaces:**
- Consumes: Task 2 tables, `LotPlantResolver.resolve`, `PlantProfileService.activeFor`.
- Produces:
  - `GET /api/v1/packaging/lots/{lotId}/art` (`PACKAGING_VIEW`) → `LotArtView(boolean applicable, LotArt art, List<ArtChoice> choices)`; `LotArt(UUID specId, int versionNo, String market, String plantCode, String source, UUID woId, Instant recordedAt, boolean sample)`; `ArtChoice(UUID specVersionId, UUID specId, String market, int versionNo, String status)`. `applicable` is true only for `PACKAGING` items.
  - `POST` same path (`QA_RELEASE` on the lot's plant) body `{"specVersionId", "printedForFactoryId"}` → `LotArtView`.

Rules: output of a `CONVERSION` pin inserts `lot_spec` with the pinned version and plant code. An existing row with the same version and plant is left alone; any other existing row raises `LOT_ART_CONFLICT`. A supplier record needs: the version's spec names the lot's item (`LOT_ART_ITEM_MISMATCH`), status `ACTIVE`, `SUPERSEDED` or `RETIRED` (`PACKAGING_SPEC_NOT_APPROVED`), and an `ACTIVE` profile for the printed-for factory.

- [ ] **Step 1: Failing ITs:**
  - `outputOfAConversionRunRecordsThePinnedArtOnTheLot`
  - `aRetriedOutputKeepsOneArtRecord`
  - `aSecondRunWithOtherArtCannotReuseTheLotNumber` (422 `LOT_ART_CONFLICT`, no ledger row, `completed_base_qty` unchanged)
  - `outputOfAnUnpinnedRunRecordsNothing`
  - `qaRecordsSupplierArtAndCanCorrectIt` (second POST replaces, one audit row each)
  - `inHouseArtCannotBeOverwritten`
  - `draftArtAndOtherItemsArtAreRefused`
  - `aUserOfAnotherFactoryGetsNotFound`; `withoutQaReleaseRecordingIsForbidden`
- [ ] **Step 2: Run and see them fail.**
- [ ] **Step 3: Implement.** `recordOutputArt(o.id(), p.lotId())` goes right after the posting in `output`, inside the same transaction.
- [ ] **Step 4: Run** `ConversionWorkOrderIT,LotArtIT,WorkOrderExecutionIT,StandaloneArchitectureTest`. All pass.
- [ ] **Step 5: Commit** `packaging: packaging lots carry the art printed on them`

### Task 4: What a work order will print (read endpoint)

**Files:**
- Create: `com/sbn/packaging/{WorkOrderPackagingController,WorkOrderPackagingDtos}.java`
- Modify: `com/sbn/packaging/WorkOrderPackagingService.java`
- Test: `ConversionWorkOrderIT` (extend)

**Interfaces — Produces:** `GET /api/v1/packaging/work-orders/{woId}` (`PACKAGING_VIEW` on the work order's factory, else 404) → `WorkOrderPackaging(String kind, List<String> markets, Pin pin, String problem)`; `Pin(UUID specId, int versionNo, String market, UUID plantFactoryId, String plantCode, String versionStatus, boolean sample)`. `kind` is null when nothing applies; `markets` are those with an `ACTIVE` version; `problem` is `PACKAGING_SPEC_NOT_ACTIVE` or null.

- [ ] **Step 1: Failing ITs:** `beforeReleaseTheViewListsTheMarkets`, `afterReleaseItReturnsThePin`, `aPlainItemHasNoKind`, `aViewerOfAnotherFactoryGetsNotFound`.
- [ ] **Step 2: Run and see them fail** (404 everywhere).
- [ ] **Step 3: Implement** on `WorkOrderHeaderPort`, reusing the candidate query of Task 2.
- [ ] **Step 4: Run** the class. All pass.
- [ ] **Step 5: Commit** `packaging: read what a work order prints`

### Task 5: Conversion run on the work order page

**Files:**
- Modify: `fms-web/src/features/packaging/{api,hooks,types,SpecDetailPage}.ts(x)`, `fms-web/src/features/wo/{api,hooks,WorkOrderDetailPage}.ts(x)`
- Create: `fms-web/src/features/packaging/{WoPackagingSection,PackagingItemControl}.tsx`
- Test: `WoPackagingSection.test.tsx`, `PackagingItemControl.test.tsx`, existing `WorkOrderDetailPage` and `api` tests

**Interfaces:**
- Consumes: Tasks 2 and 4 endpoints; `SpecProofPanel({specId, versionNo})`.
- Produces: `packagingApi.workOrders.get(woId)`, `packagingApi.specs.setPackagingItem(specId, itemId | null)`, `woApi.release(id, choice?: ReleaseChoice)` with `ReleaseChoice = { market?: string; printedForFactoryId?: string }`, `WoPackagingSection({ workOrder, onChoice }: { workOrder: WorkOrder; onChoice: (c: ReleaseChoice, ready: boolean) => void })`.
- `SpecProofPanel` gains optional `factoryId?: string`: when set, the plant is fixed, the plant picker is hidden and the mode starts at `press`.

Behaviour: the section renders nothing without `PACKAGING_VIEW` or when `kind` is null. Draft work order: market select when more than one; "Print for plant" select for `CONVERSION` (default: own factory); `ready` is false until a needed market is picked, and the page disables Release then. After release: "Pinned: <market> v<n>, plant <code>" (plus "Sample"), link to the spec, the press preview; for `CONVERSION` also planned, completed and scrapped quantities from the data the page already has. `problem` shows as a warning, and so does a pin whose `versionStatus` is not `ACTIVE`. The server's refusal message shows as the page does for other release errors.

- [ ] **Step 1: Failing tests:** `hidesItselfForAnItemWithNoSpec`, `asksForAMarketAndBlocksReleaseUntilPicked`, `offersAnotherPlantOnlyForAConversionRun`, `releasePassesTheChoiceAsQueryParams`, `afterReleaseShowsThePinAndAPressProofForThatPlant`, `warnsWhenTheSpecIsNotActive`, `warnsWhenThePinnedVersionIsNoLongerActive`, `setsAndClearsThePrintedPackagingItem` (only with org-wide `PACKAGING_MANAGE`, and shows the server's `PACKAGING_ITEM_TAKEN` message).
- [ ] **Step 2: Run and see them fail.**
- [ ] **Step 3: Implement.** Replace the `PrintedPackaging` line in `SpecDetailPage` with `PackagingItemControl`.
- [ ] **Step 4: Run** vitest, eslint, build. All pass.
- [ ] **Step 5: Commit** `packaging web: conversion run shows and pins the art`

### Task 6: Art on the lot page

**Files:**
- Modify: `fms-web/src/features/packaging/{api,hooks,types}.ts`, `fms-web/src/features/lots/LotDetailPage.tsx`
- Create: `fms-web/src/features/packaging/LotArtSection.tsx`
- Test: `LotArtSection.test.tsx`, `LotDetailPage.test.tsx`

**Interfaces:**
- Consumes: Task 3 endpoints.
- Produces: `packagingApi.lotArt.get(lotId)`, `.record(lotId, { specVersionId, printedForFactoryId })`, `LotArtSection({ lotId }: { lotId: string })`.

Behaviour: nothing without `PACKAGING_VIEW` or when `applicable` is false. Shows market, version, printed-for plant, source (and work order link for `CONVERSION`), or "No art recorded for this lot." With `QA_RELEASE` and no in-house record: "Record art" / "Correct art" dialog with a version select from `choices` (labelled with market, version, status) and a plant select from `ACTIVE` profiles.

- [ ] **Step 1: Failing tests:** `hiddenForANonPackagingLot`, `showsTheRecordedArt`, `saysWhenNoArtIsRecorded`, `qaRecordsSupplierArt`, `offersNoChangeForInHouseArt`, `offersNothingWithoutQaRelease`.
- [ ] **Step 2: Run and see them fail.**
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** vitest, eslint, build. All pass.
- [ ] **Step 5: Commit** `packaging web: lot page shows and records packaging art`

## Closing checks

- `./mvnw clean test` in `fms-backend`. Expected: BUILD SUCCESS. A Testcontainers start timeout is rerun, not ignored.
- `npx vitest run && npx eslint . && npm run build` in `fms-web`.
- One live pass on the dev stack, if a login is available: approve a spec and a plant profile, set the packaging item, release a conversion work order, record output, open the lot.

## Not in this plan

Match gate and Pack & release tab (P4); dossier snapshot (P5); dev-seed data for conversion runs; a mobile release screen for the market choice (mobile release still works when there is one market).
