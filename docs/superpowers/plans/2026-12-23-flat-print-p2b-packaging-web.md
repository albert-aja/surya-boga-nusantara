# Flat Print P2b — Packaging Spec Web Screens Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let QA and RA list, edit, submit, approve and preview packaging specs and plant print profiles in the web app, drawing every proof with the existing `<FlatPrintPreview />` from the server's proof payload.

**Architecture:** A new `fms-web/src/features/packaging/` feature that mirrors the BOM feature (api, hooks, list page, detail page with version chips and approval actions). The server is the authority: the preview only ever draws `GET .../proof`, never locally assembled data. A pure mapper turns the editor form into the spec `content` JSON the backend validates. The backend (P2a) is merged on `main`; this plan changes no backend code.

**Tech Stack:** React 19, MUI 9, react-router, TanStack Query, axios `apiClient`, vitest + Testing Library, the P1 renderer in `features/flatprint/`.

**Spec:** `docs/superpowers/specs/2026-12-19-flat-print-packaging-design.md` (Screens, section 3). Backend contract: `docs/domain/flatprint-proof.example.json`, DTOs in `fms-backend/src/main/java/com/pms/packaging/SpecDtos.java` and `PlantProfileDtos.java`, content rules in `SpecContentValidator.java`.

## Global Constraints

- Strictly inside-the-factory operational UI. No e-commerce catalog or storefront features. No OSS, SIHALAL or e-Reg BPOM submission workflows (we store and check; we never file).
- Domestic-only marks (`BPOM RI MD`, BPOM QR, `SNI`) are hidden on Export: the editor does not show those fields for an Export spec and always sends `sni_standard_back: null` and `bpom_qr_payload: null` for it (the backend refuses any non-null value with `EXPORT_MARKS_PRESENT`, even `""`).
- Single-plant manufacturer info must match the active plant: the preview's factory comes from an ACTIVE plant print profile, and the plant code shown is the server's `1_plant.plant_code` (TNG, NGW, SMK, BJM, MKS today).
- The web never computes regulatory values: no %AKG, no BPOM number, no GTIN. It shows what the proof returns.
- Vectors only for barcodes (already done in P1); no raw HTML anywhere (`dangerouslySetInnerHTML` stays limited to the two bwip-js uses).
- Permissions: view needs `PACKAGING_VIEW`; create, edit, submit and discard need org-wide `PACKAGING_MANAGE`; approve, reject and retire need org-wide `PACKAGING_APPROVE` (use `hasOrgWide`, as BOM does). Maker is not checker: hide Approve and Reject from the person who submitted.
- Field limits from the validator (enforce with `maxLength`, so a draft never fails shape): short fields (`size_code`, `net_*_display`, `serving_size`, `per_100`, `per_serving`, `akg_pct`) 20 characters; `flavor_name` and nutrition labels 100; ingredients, consumer care, SNI, QR payload, importer, product_of 2000 (QR 300 to submit); allergen entries 100; `flavor_code` matches `^[A-Z0-9_]{2,40}$`; `servings_per_pack` a whole number of at least 1; at most two languages, from `id` and `en`.
- Handling codes: `RESEAL`, `DRY_PLACE`, `BIN`, `COLD`, `SHAKE`.
- Run `npm ci` in the new worktree before the first test. vitest does not type-check: run `npm run build` before each commit. Known flake on main: `ShiftsPage.test.tsx` "allows creating a shift…" times out under full-suite load and passes alone; note it, do not fix it here.

## Review Focus

1. **Export editing:** an Export spec's editor shows no SNI or QR field, and `formToContent` sends both as `null` even if the form state still holds text, so a spec loaded with stale text never echoes it back. Tasks 2 and 3.
2. **Stale or wrong-plant preview:** after changing the version or the factory the panel never keeps drawing the previous proof while loading or after a 422 (`PLANT_PRINT_PROFILE_MISSING`, `PLANT_CODE_MISMATCH`); the server message is shown in the panel. Task 5.
3. **Maker is not checker:** Approve and Reject appear only for an org-wide `PACKAGING_APPROVE` holder who is not the submitter; draft actions only for the author with org-wide `PACKAGING_MANAGE`; Retire only on an ACTIVE version. Tasks 5 and 6.
4. **Draft and sample honesty:** a proof with `spec_status: "DRAFT"` or `sample: true` shows a text banner next to the renderer's own mark; an ACTIVE sample spec says "SAMPLE DATA", never "approved for press". Task 5.
5. **Half-finished editing and server errors:** a draft with blank optional fields saves (valid shape); a submit that the server refuses with `SPEC_INCOMPLETE` shows the missing field names; `PUT` always sends `sample` explicitly (the backend clears it when omitted). Tasks 2, 3 and 5.

---

### Task 1: Types, API client, hooks, contract test

**Files:**
- Create: `fms-web/src/features/packaging/types.ts`, `api.ts`, `hooks.ts`, `statusColor.ts`
- Test: `fms-web/src/features/packaging/api.test.ts`, `contract.test.tsx`

**Interfaces:**
- Produces (`types.ts`): `SpecStatus = "DRAFT" | "IN_REVIEW" | "ACTIVE" | "SUPERSEDED" | "RETIRED"`; `SpecSummary { id, itemId, itemCode, itemName, market, brand, flavorCode, sizeCode, packagingItemId, currentVersionNo, currentStatus, latestVersionNo, latestStatus, sample }`; `SpecVersionSummary { versionNo, status, sample, effectiveFrom, createdBy, submittedBy, approvedBy, decidedAt, decisionNote }`; `SpecDetail { summary: SpecSummary; versions: SpecVersionSummary[] }`; `SpecContent` (the six keys the backend accepts: `brand`, `layout_family`, `flavor_code`, `2_flavor_recipe`, `3_pack_size`, `4_market_region` with `regulatory: { sni_standard_back, bpom_qr_payload }`, `handling_icons`, `consumer_care`, `importer`, `product_of`); `SpecVersion { id, specId, versionNo, status, sample, effectiveFrom, createdBy, submittedBy, approvedBy, decidedAt, decisionNote, content: SpecContent }`; `SpecListParams { itemId?, brand?, flavorCode?, market? }`; `CreateSpecInput { itemId, market, packagingItemId?, effectiveFrom, sample, content }`; `VersionInput { effectiveFrom, sample, content }`; `PlantProfile { id, factoryId, plantCode, versionNo, status, sample, companyName, addressLines, halalCertId, sharedLineAllergens: {id?, en?}, effectiveFrom, createdBy, submittedBy, approvedBy, decidedAt, decisionNote }`; `PlantProfileInput { factoryId, plantCode, companyName, addressLines, halalCertId, sharedLineAllergens, effectiveFrom, sample }`; `ProofPayload = FlatPrintPayload & { proof_meta: { spec_id, version_no, plant_factory_id, content_hash, generated_at } }`; `ProofParams { factoryId?, lotId?, plantCode? }`. Field names are the camelCase of the Java records (the proof payload stays snake_case as the contract file shows).
- Produces (`api.ts`): `packagingApi.specs`: `list(params)`, `get(id)`, `version(id, no)`, `create(input)`, `newVersion(id, input)`, `update(id, no, input)`, `discard(id, no)`, `submit(id, no)`, `approve(id, no, note?)`, `reject(id, no, note)`, `retire(id, no, note?)`, `proof(id, no, params)`; `packagingApi.profiles`: `list(factoryId?)`, `get(id)`, `create(input)`, `update(id, input)`, `submit(id)`, `approve(id, note?)`, `reject(id, note)`, `retire(id, note?)`. URLs: `/api/v1/packaging/specs…` and `/api/v1/packaging/plant-profiles…`, exactly as the controllers map them.
- Produces (`hooks.ts`): `useSpecs(params)`, `useSpec(id)`, `useSpecVersion(id, no)`, `useProof(id, no, params)` (disabled until `params.factoryId` is set; key `["packaging-proof", id, no, params]`), `useCreateSpec()`, `useNewSpecVersion(id)`, `useUpdateSpecVersion(id, no)`, `useSpecAction(id, no)` with `SpecAction = {kind:"submit"} | {kind:"discard"} | {kind:"approve", note?} | {kind:"reject", note} | {kind:"retire", note?}`, `useProfiles(factoryId?)`, `useSaveProfile()` (create or update), `useProfileAction()`. Mutations invalidate `["specs"]`, `["spec", id]`, `["spec-version", id]`, `["packaging-proof", id]` (profiles: `["profiles"]` and `["packaging-proof"]`), and snack a success message like `bom/hooks.ts`.
- Produces (`statusColor.ts`): `specStatusColor(status)` and `specStatusLabel(status)` ("In review", "Active", "Superseded", "Retired", "Draft"), same colors as `bom/statusColor.ts` for the same states.

- [ ] **Step 1: Write the failing tests.** `api.test.ts` (mock `../../lib/apiClient`): `specs.list` sends the params as query; `specs.newVersion` POSTs `/api/v1/packaging/specs/{id}/versions` with the body; `specs.update` PUTs `/versions/{no}` with `{effectiveFrom, sample, content}`; `specs.proof` GETs `/versions/{no}/proof` with `factoryId`, `lotId`, `plantCode` as params; `specs.reject` POSTs `{note}`; `profiles.update` PUTs `/api/v1/packaging/plant-profiles/{id}`. `contract.test.tsx`: read `../../../../docs/domain/flatprint-proof.example.json` with `fs` (path relative to `import.meta.dirname`), assert it satisfies `ProofPayload` (a typed `const p: ProofPayload = JSON.parse(...)` plus the top-level key list `spec_status, sample, brand, layout_family, flavor_code, market, gtin, 1_plant, 2_flavor_recipe, 3_pack_size, 4_market_region, 5_live_overprint, proof_meta`), `getLayout(p.layout_family)` exists, and `<FlatPrintPreview payload={p} mode="proof" />` renders its plate image `alt` without throwing and without any `OVERFLOW`, `PLANT_CODE_MISMATCH` or `GTIN_NOT_EAN13` warning (collect via `onWarnings`).
- [ ] **Step 2: Run** `npx vitest run src/features/packaging`. Expected: FAIL (modules missing).
- [ ] **Step 3: Implement** `types.ts`, `api.ts`, `hooks.ts`, `statusColor.ts` as the Interfaces block says. Follow `features/bom/api.ts` and `hooks.ts` for style.
- [ ] **Step 4: Run** the same command, then `npx eslint src/features/packaging` and `npm run build`. Expected: PASS, clean.
- [ ] **Step 5: Commit** `"packaging web: types, api, hooks, proof contract test"`.

### Task 2: Editor form model and content mapper

**Files:**
- Create: `fms-web/src/features/packaging/specForm.ts`
- Test: `fms-web/src/features/packaging/specForm.test.ts`

**Interfaces:**
- Consumes: `SpecContent`, `Brand` (`features/flatprint/types`), `LAYOUT_FAMILIES`, `PLATES`.
- Produces: `BRAND_LAYOUT: Record<Brand, string>` (`VELO` → `POP_ART_POUCH_V1`, `LOKA` → `BATIK_WHITE_GROUND_V1`, `TEYA` → `WRAP_LABEL_PET_V1`); `isVolumeBrand(brand)` (TEYA only); `flavorsOf(brand): {code, name?}[]` (flavors that have a plate in `PLATES`); `interface SpecForm` (flat strings and arrays: `brand`, `flavorCode`, `flavorNameId/En`, `ingredientsId/En`, `allergensId/En` (comma separated), `servingSize`, `rows: {labelId, labelEn, per100, perServing, akgPct}[]`, `sizeCode`, `netDisplay`, `servings: string`, `languages: ("id"|"en")[]`, `sni`, `qr`, `handling: string[]`, `careId/En`, `importer`, `productOf`, `effectiveFrom`, `sample: boolean`); `emptyForm(market): SpecForm` (Domestic: languages `["id"]`; Export: `["en"]`; one empty nutrition row; today's date; `sample: false`); `contentToForm(content: SpecContent, v: {effectiveFrom, sample}): SpecForm`; `formToContent(form: SpecForm, market: string): SpecContent`; `formLimits` (the character limits above, used by the dialog).

- [ ] **Step 1: Write the failing tests** (`specForm.test.ts`): `BRAND_LAYOUT` covers exactly `LAYOUT_FAMILIES`; `flavorsOf("LOKA")` returns the five Loka codes from the plate manifest; `formToContent` for Domestic keeps `sni_standard_back` and `bpom_qr_payload` text and sets `importer` and `product_of` to `null`; for `EXPORT_SG` it sets `sni_standard_back` and `bpom_qr_payload` to `null` **even when the form holds text** and keeps `importer` and `product_of`; blank optional strings are omitted from localized objects, not sent as `""`; allergens `"Kelapa, Susu "` becomes `["Kelapa","Susu"]` and `""` becomes `[]`; a Teya form sends `net_volume_display` and no `net_weight_display`, a Velo or Loka form the reverse; `servings` `"2"` becomes the number `2`; `languages` order is kept; round trip `formToContent(contentToForm(c, v), market)` equals the Loka content of `PackagingFixtures.LOKA_CONTENT` (copy it into the test as a literal) apart from key order; every produced content for the three brands passes a local `shapeErrors(content, market)` helper in the test that re-implements the validator's required keys (the six top-level keys, `size_code`, the right `net_*_display`, `servings_per_pack` integer ≥ 1, one or two languages).
- [ ] **Step 2: Run** `npx vitest run src/features/packaging/specForm.test.ts`. Expected: FAIL.
- [ ] **Step 3: Implement** the mapper as pure functions. No React.
- [ ] **Step 4: Run** the test, eslint and `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging web: spec form model and content mapper"`.

### Task 3: Spec editor dialog

**Files:**
- Create: `fms-web/src/features/packaging/SpecEditorDialog.tsx`
- Test: `fms-web/src/features/packaging/SpecEditorDialog.test.tsx`

**Interfaces:**
- Consumes: Task 2 (`SpecForm`, `emptyForm`, `contentToForm`, `formToContent`, `flavorsOf`, `formLimits`, `BRAND_LAYOUT`), Task 1 hooks, `itemsApi.list({kind: "FINISHED_GOOD"})`, `handlingLabels.ts` for the handling checkbox labels.
- Produces: `default function SpecEditorDialog(props: { open: boolean; onClose: () => void } & ({ mode: "create"; itemId?: string; market?: string } | { mode: "edit"; specId: string; market: string; version: SpecVersion } | { mode: "newVersion"; specId: string; market: string; from: SpecVersion })): JSX.Element`. `create` asks for the finished-good item (a select; preselected and locked when `itemId` is given) and the market (`DOMESTIC_ID` or `EXPORT_SG`, locked when given), then the form; `edit` saves with `useUpdateSpecVersion`; `newVersion` prefills from `from` and saves with `useNewSpecVersion`. On success it calls `onClose`. Create navigates nowhere itself: it returns through `onCreated?: (specId: string) => void`.

- [ ] **Step 1: Write the failing tests** (mock `./api` and `../items/api`): (a) create with Domestic shows the SNI and QR fields and no importer or product-of fields; with `EXPORT_SG` it shows importer and product-of and **no** SNI or QR field; (b) changing the brand to Teya swaps the weight field for a volume field and resets the flavor to a Teya flavor from the manifest; (c) saving a mostly blank draft (item, market, brand, flavor, size code, net display, servings only) calls `specs.create` once with `content` that has valid shape and `sample` sent as an explicit boolean; (d) typing 21 characters into `size_code` is not possible (`maxLength` 20); (e) edit of an Export version whose loaded content carries stale `sni_standard_back` text still saves `null` for it; (f) `edit` calls `specs.update(specId, versionNo, {effectiveFrom, sample, content})` with `sample` equal to the stored value when the user did not touch it; (g) `newVersion` prefills the flavor name and nutrition rows from `from` and calls `specs.newVersion`; (h) a server error leaves the dialog open and shows the message.
- [ ] **Step 2: Run** the test file. Expected: FAIL.
- [ ] **Step 3: Implement** the dialog with MUI `Dialog`, sections for Identity (item, market, brand, flavor, effective from, sample), Recipe (names, ingredients with a hint that `**word**` marks an allergen, allergens, serving size, nutrition rows with add and remove), Pack (size code, net display, servings), Market (languages, handling icons, consumer care, SNI and QR for Domestic only, importer and product-of for Export only). Fields past the limits are prevented with `maxLength` from `formLimits`.
- [ ] **Step 4: Run** the test, eslint, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging web: spec editor dialog"`.

### Task 4: Spec list page, routes, navigation, approvals filter

**Files:**
- Create: `fms-web/src/features/packaging/SpecListPage.tsx`, `SpecListPage.test.tsx`
- Modify: `fms-web/src/App.tsx`, `fms-web/src/lib/navigation.ts`, `fms-web/src/lib/navigation.test.ts`, `fms-web/src/features/approvals/ApprovalsPage.tsx`, `ApprovalsPage.test.tsx` (only if it asserts the filter list)

**Interfaces:**
- Consumes: `useSpecs`, `specStatusColor`, `SpecEditorDialog` (mode `create`).
- Produces: route `packaging/specs` (`SpecListPage`, permission `PACKAGING_VIEW`), nav entry "Packaging specs" under "Items & BOM"; the lab route `packaging/lab` and its nav entry change from `ITEM_VIEW` to `PACKAGING_VIEW` (the design says so; the permission now exists). `DOC_TYPES` in `ApprovalsPage.tsx` gains `"PACKAGING_SPEC"` and `"PLANT_PRINT_PROFILE"`.

- [ ] **Step 1: Write the failing tests.** `SpecListPage.test.tsx`: rows show item code and name, market, brand, flavor, size, a status chip from `latestStatus` ("Active" when `currentStatus` is `ACTIVE`; an open draft or review shows beside it, as the BOM list does), a "Sample" chip when `sample`; the item code links to `/packaging/specs/{id}`; filters for brand, market and a text search over item code or name call `specs.list` with `brand` and `market`; **New spec** shows only with org-wide `PACKAGING_MANAGE` (same pattern as `BomListPage.test.tsx`). `navigation.test.ts`: the new entry needs `PACKAGING_VIEW` and the lab entry too. `ApprovalsPage`: the document type filter offers the two new types.
- [ ] **Step 2: Run** `npx vitest run src/features/packaging/SpecListPage.test.tsx src/lib/navigation.test.ts src/features/approvals`. Expected: FAIL.
- [ ] **Step 3: Implement** the page like `BomListPage.tsx` (client-side text filter; brand and market as query params), wire the lazy route and nav entry, switch the lab permission, extend `DOC_TYPES`.
- [ ] **Step 4: Run** the three test targets, eslint, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging web: spec list, routes, nav, approvals doc types"`.

### Task 5: Spec detail page with proof preview and approval actions

**Files:**
- Create: `fms-web/src/features/packaging/SpecDetailPage.tsx`, `SpecProofPanel.tsx`, `DecisionDialog.tsx`
- Test: `SpecDetailPage.test.tsx`, `SpecProofPanel.test.tsx`
- Modify: `fms-web/src/App.tsx` (route `packaging/specs/:id`, permission `PACKAGING_VIEW`)

**Interfaces:**
- Consumes: Task 1 hooks, Task 3 dialog, `FlatPrintPreview`, `printPreview`, `useProfiles`, `orgApi.factories`.
- Produces: `DecisionDialog` (`props: { open: boolean; title: string; confirmLabel: string; requireNote: boolean; hint?: string; danger?: boolean; onClose: () => void; onConfirm: (note: string) => Promise<boolean> | void }`; blank required note shows "A note is required"), reused by Task 6. `SpecProofPanel(props: { specId: string; versionNo: number })`: a factory select built from ACTIVE plant profiles (label `TNG – Tangerang`; default the first; none → "No active plant print profile yet"), `useProof(specId, versionNo, { factoryId })`, mode toggle (proof / press), slot guides switch, Print button, the server's message when the call is refused, and banners (below). `SpecDetailPage`: header with item, market and brand; version chips (`v2 Active`, like BOM); actions per rules below; the proof panel for the shown version; links to the same item's other markets and to the same brand and flavor in other sizes (from `specs.list`).

- [ ] **Step 1: Write the failing tests.** `SpecProofPanel.test.tsx`: (a) draws the preview from the proof (`gtin`, plant code visible in the manufacturer slot text); (b) a proof with `spec_status: "DRAFT"` shows the text "Draft — not for press"; a proof with `spec_status: "ACTIVE"` and `sample: true` shows "Sample data" and does not say "approved"; (c) a 422 response (`PLANT_PRINT_PROFILE_MISSING`) shows its message and **draws no preview** (not the previous one); (d) changing the factory while the second request is pending shows a loading state, not the first factory's plant address; (e) with no active profile the select is replaced by the hint and no proof is requested; (f) switching to `press` leaves the inkjet window blank. `SpecDetailPage.test.tsx`: (g) author with org-wide `PACKAGING_MANAGE` sees Submit, Edit draft and Discard on a `DRAFT`; (h) a viewer without it sees none; (i) a `PACKAGING_APPROVE` holder sees Approve and Reject on `IN_REVIEW` only when not the submitter; the submitter sees neither; (j) Retire shows only on an `ACTIVE` version; (k) Reject needs a note; (l) "New version" is offered when no draft or review exists and opens the dialog prefilled; (m) a submit refused with `SPEC_INCOMPLETE` shows the server message listing the fields; (n) `approvedBy` is not shown for a version that is not Active, Superseded or Retired (the backend keeps the rejecter there); (o) the sibling links point to the other market's spec and to the other sizes.
- [ ] **Step 2: Run** `npx vitest run src/features/packaging`. Expected: FAIL.
- [ ] **Step 3: Implement** the three components and the route. Follow `BomDetailPage.tsx` for the action flow and error handling (`run`, `message`).
- [ ] **Step 4: Run** the packaging tests, eslint, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging web: spec detail with proof preview and approval actions"`.

### Task 6: Plant print profiles page

**Files:**
- Create: `fms-web/src/features/packaging/PlantProfilesPage.tsx`, `ProfileDialog.tsx`
- Test: `PlantProfilesPage.test.tsx`
- Modify: `fms-web/src/App.tsx` (route `packaging/plant-profiles`, `PACKAGING_VIEW`), `fms-web/src/lib/navigation.ts` (entry "Plant print profiles") and its test

**Interfaces:**
- Consumes: `useProfiles`, `useSaveProfile`, `useProfileAction`, `DecisionDialog`, `orgApi.factories`.
- Produces: `ProfileDialog(props: { open: boolean; onClose: () => void; profile?: PlantProfile })`. Fields: factory (create only), plant code (`^[A-Z]{2,8}$`, upper-cased as typed), company name (150), up to six address lines (150 each; blank lines are dropped by the server), Halal certificate id (60), shared-line allergens Indonesian and English (300 each), effective from, sample. `PlantProfilesPage`: a table of profiles (factory name, plant code, version, status chip, sample chip, effective from) with row actions by the same rules as specs.

- [ ] **Step 1: Write the failing tests:** (a) rows show factory name and plant code with a status chip; (b) New profile only with org-wide `PACKAGING_MANAGE`; (c) the dialog uppercases the plant code and limits it to 8 characters; (d) saving calls `profiles.create` with `sample` explicit; editing a `DRAFT` calls `profiles.update(id, …)`; (e) Submit, Approve, Reject, Retire follow the maker-not-checker rules; (f) a `PLANT_CODE_IN_USE` 409 on approve shows the server message; (g) a `SPEC_INCOMPLETE` refusal on submit shows the message; (h) the page says "A wrong address or Halal ID is a regulatory error: changes need approval" as a one-line note.
- [ ] **Step 2: Run** `npx vitest run src/features/packaging/PlantProfilesPage.test.tsx src/lib/navigation.test.ts`. Expected: FAIL.
- [ ] **Step 3: Implement** the page and dialog; add the route and nav entry.
- [ ] **Step 4: Run** the tests, eslint, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging web: plant print profiles"`.

### Task 7: Packaging section on the item page

**Files:**
- Modify: `fms-web/src/features/items/ItemDetailPage.tsx`, `ItemDetailPage.test.tsx`

**Interfaces:**
- Consumes: `useSpecs({ itemId })`, `specStatusLabel`, `SpecEditorDialog` (mode `create`, `itemId` given).
- Produces: a "Packaging specs" section shown only when the item `kind` is `FINISHED_GOOD` and the user has `PACKAGING_VIEW`: one row per spec (market, status chip, link to `/packaging/specs/{id}`), and a **New spec** button with org-wide `PACKAGING_MANAGE` that opens the dialog with the item locked.

- [ ] **Step 1: Write the failing tests** (extend `ItemDetailPage.test.tsx`; mock `../packaging/api`): a finished good with two specs lists both with links; a raw material shows no section; without `PACKAGING_VIEW` no section and no request; New spec opens the dialog with this item preselected.
- [ ] **Step 2: Run** `npx vitest run src/features/items/ItemDetailPage.test.tsx`. Expected: FAIL.
- [ ] **Step 3: Implement** the section.
- [ ] **Step 4: Run** the test, eslint, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging web: packaging specs on the item page"`.

### Task 8: Slice check

- [ ] **Step 1:** In `fms-web`: `npx vitest run`, `npx eslint .`, `npm run build`. Expected: all PASS; the one known `ShiftsPage` timeout may appear under load and must pass when run alone (`npx vitest run src/features/shifts/ShiftsPage.test.tsx`); report it by name if seen.
- [ ] **Step 2:** Confirm no backend file changed (`git diff main --stat -- fms-backend` is empty) and that `grep -rn "dangerouslySetInnerHTML" src` still lists only the two bwip-js files.
- [ ] **Step 3:** Report to the user what could **not** be checked: the screens run only against mocked APIs here (no live backend login in this environment), so the first look at a real spec and a real proof is the user's; name the unverified browser Print and Save-as-PDF output from P1 as still open.
- [ ] **Step 4:** Report the deferred P2a minors that touch these screens: `effective_from` has no effect at approval (a future-dated version goes ACTIVE at once; the editor says "effective from" and the page should not promise otherwise); the editor works around "PUT without `sample` clears it" by always sending it.
