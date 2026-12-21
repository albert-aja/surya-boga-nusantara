# Flat Print P1 — Renderer, Plates, Layouts, Layout Lab Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship `<FlatPrintPreview />` for Velo, Loka and Teya in the web app: versioned layout files that reproduce the coordinate maps, optimized plates, vector EAN-13 and QR, proof/press modes, slot guides, print CSS, and a layout lab page to tune it with sample data. Web only, no backend.

**Architecture:** A pure renderer. A layout JSON per `layout_family` gives percent slot boxes; a plate manifest gives the art. The component lays absolutely positioned HTML slots over the plate image, sizes text in container-query units, shrinks text to fit and reports overflow. A payload in the 5-layer JSON contract is the only data input; P2 will make the server produce it. Barcodes come from `bwip-js` as SVG in a lazy chunk.

**Tech Stack:** React 19, MUI 9, TypeScript (`erasableSyntaxOnly`, `verbatimModuleSyntax`), Vite 8, vitest + jsdom + Testing Library, `bwip-js` (new), `sharp` (new, dev only, plate build script).

**Spec:** `docs/superpowers/specs/2026-12-19-flat-print-packaging-design.md` (project P1 of 5). Slot truth: `docs/domain/packaging-coordinate-maps.md`.

## Global Constraints
- **Scope: three brands.** Velo, Loka and Teya, the brands with coordinate maps. `assets/products/flat-print/` also holds `benza` (5 flavors, front and back) and `mooyo` (10 single images); they have no maps, so they are out of P1. Adding a brand later means a layout JSON, its plates in the build script's table and a manifest entry, with no renderer change (`Brand` then gains the new value).
- The 5-layer payload keys are exactly `1_plant`, `2_flavor_recipe`, `3_pack_size`, `4_market_region`, `5_live_overprint`; inner field names are snake_case as in the coordinate maps (`show_halal_front`, `bpom_md`, `net_weight_display`, `servings_per_pack`, `handling_icons`, `consumer_care`, `ingredients_text`, `allergens_bold`).
- Layout families: `POP_ART_POUCH_V1` (Velo), `BATIK_WHITE_GROUND_V1` (Loka), `WRAP_LABEL_PET_V1` (Teya). Dual plates are `3:4`, the wrap is `21:9`.
- Domestic-only marks (`BPOM RI MD` text, BPOM QR, SNI text) are drawn only when `market === "DOMESTIC_ID"`, whatever the payload carries.
- Barcodes and QR are vectors made in code. EAN-13 only: 13 digits with a valid check digit, otherwise an error mark and no bars.
- No raw HTML from data: ingredient text uses a `**bold**` marker parsed into `<strong>`; allergens are also shown in a bold "Contains" line from `allergens_bold`. The only `dangerouslySetInnerHTML` allowed is the SVG string returned by `bwip-js`, from validated input.
- A payload with `spec_status !== "ACTIVE"` or `sample === true` always shows its mark (`DRAFT — NOT FOR PRESS`, `SAMPLE DATA`), in both modes and in print.
- Plates ship as `webp` in `fms-web/public/plates/` (the web image builds from `./fms-web` only). Source images stay in `assets/products/flat-print/`.
- Web conventions: feature folder `fms-web/src/features/flatprint/`, tests beside code, MUI 9 `Stack` takes `alignItems`/`flexWrap` through `sx`, vitest does not type-check so run `npm run build` before each commit.
- Commands run in `fms-web`: `npx vitest run <path>`, `npx eslint .`, `npm run build`. No backend changes, no migrations.

## Review Focus
1. **Export payload that still carries domestic values** (`bpom_md`, `sni_standard_back`, `bpom_qr_payload`): nothing domestic is drawn. Task 5.
2. **A real, very long ingredients text:** shrinks to the floor size, then raises `OVERFLOW`, never clipped silently. Tasks 3 and 5.
3. **GTIN of 14 digits, 12 digits, letters or a bad check digit:** an error mark and `GTIN_NOT_EAN13`, no bars. Tasks 3 and 4.
4. **Missing optional data** (no nutrition rows, no handling icons, `bpom_md` null on Domestic, no importer on Export): a visible `MISSING` placeholder and a `MISSING_FIELD` warning, never a blank slot or a crash. Task 5.
5. **QR payload with markup or very long text:** no script element is created, and over 300 characters is refused with `QR_PAYLOAD_TOO_LONG`. Task 4.

---

### Task 1: Types and layout files pinned to the coordinate maps

**Files:**
- Create: `fms-web/src/features/flatprint/types.ts`
- Create: `fms-web/src/features/flatprint/layouts/pop_art_pouch_v1.json`, `batik_white_ground_v1.json`, `wrap_label_pet_v1.json`, `index.ts`
- Test: `fms-web/src/features/flatprint/layouts/layouts.test.ts`
- Modify: `fms-web/tsconfig.app.json` (add `"resolveJsonModule": true`)

**Interfaces (Produces, all in `types.ts`, exact):**
```ts
export type Brand = "VELO" | "LOKA" | "TEYA";
export type Lang = "id" | "en";
export type Market = "DOMESTIC_ID" | `EXPORT_${string}`;
export type Mode = "proof" | "press";
export type Localized = Partial<Record<Lang, string>>;
export type SlotKind = "halal_badge" | "bpom_md" | "net_weight" | "net_volume" | "nutrition" | "handling_care"
  | "ingredients" | "manufacturer" | "inkjet" | "scan_strip" | "ingredients_mfg" | "barcode_sni" | "bpom_qr";
export interface SlotDef { id: string; panel: "front" | "back" | "wrap"; x: number; y: number; w: number; h: number; bind: SlotKind; domesticOnly?: boolean }
export interface LayoutConfig { layout_family: string; version: number; brand: Brand; geometry: { kind: "dual" | "wrap"; aspect: "3:4" | "21:9" }; slots: SlotDef[] }
export interface NutritionRow { label: Localized; per_100?: string; per_serving?: string; akg_pct?: string }
export interface FlatPrintPayload {
  spec_status: "DRAFT" | "ACTIVE"; sample: boolean; brand: Brand; layout_family: string; flavor_code: string; market: Market; gtin: string | null;
  "1_plant": { plant_code: string; name: string; address_lines: string[]; halal_cert_id: string | null; shared_line_allergens: Localized };
  "2_flavor_recipe": { flavor_name: Localized; ingredients_text: Localized; allergens_bold: Partial<Record<Lang, string[]>>; nutrition: { serving_size: string; rows: NutritionRow[] } };
  "3_pack_size": { size_code: string; net_weight_display?: string; net_volume_display?: string; servings_per_pack: number };
  "4_market_region": { languages: Lang[]; regulatory: { show_halal_front: boolean; bpom_md: string | null; sni_standard_back: string | null; bpom_qr_payload: string | null };
    handling_icons: string[]; consumer_care: Localized; importer: string | null; product_of: string | null };
  "5_live_overprint": { kode_produksi: string; best_before: string };
}
export type WarningCode = "OVERFLOW" | "MISSING_FIELD" | "GTIN_NOT_EAN13" | "PLANT_CODE_MISMATCH" | "UNKNOWN_HANDLING_CODE" | "QR_PAYLOAD_TOO_LONG";
export interface PreviewWarning { slotId: string; code: WarningCode; detail?: string }
```
and from `layouts/index.ts`: `getLayout(family: string): LayoutConfig | undefined`, `LAYOUT_FAMILIES: readonly string[]`.

Slot → `bind` / `domesticOnly` (the geometry comes from the maps; transcribe `x, y, w, h` as numbers, percent without the sign):
`front_halal_badge` halal_badge · `front_bpom_md` bpom_md, domesticOnly · `front_net_wt` net_weight · `back_nutrition_table` nutrition · `back_handling_care` handling_care · `back_ingredients` ingredients · `back_manufacturer` manufacturer · `back_inkjet_box` inkjet · `back_scan_strip` scan_strip · `wrap_nutrition_table` nutrition · `wrap_front_halal` halal_badge · `wrap_front_bpom_md` bpom_md, domesticOnly · `wrap_front_net_vol` net_volume · `wrap_ingredients_mfg` ingredients_mfg · `wrap_inkjet_box` inkjet · `wrap_barcode_sni` barcode_sni · `wrap_bpom_qr` bpom_qr, domesticOnly. Panels: `front_*` front, `back_*` back, `wrap_*` wrap.

- [ ] **Step 1: Write the failing test** `layouts.test.ts`:
  - `pinsEverySlotToTheCoordinateMaps`: read `../../../../../docs/domain/packaging-coordinate-maps.md` with `node:fs` (path relative to the test file via `import.meta.dirname`), parse each table row of the form ``| **Panel** | `slot_id` | `x%, y%, w%, h%` | …`` under its `## n. Brand — \`FAMILY\`` heading, and assert that for each family the layout's slot ids equal the table's slot ids (no extra, none missing) and each slot's `x, y, w, h` equals the table numbers.
  - `knowsThreeFamilies`: `LAYOUT_FAMILIES` equals `["POP_ART_POUCH_V1", "BATIK_WHITE_GROUND_V1", "WRAP_LABEL_PET_V1"]`; geometry: Velo and Loka `dual`/`3:4`, Teya `wrap`/`21:9`; `getLayout("NOPE")` is `undefined`.
  - `domesticOnlyIsExactlyTheDomesticMarks`: the slots with `domesticOnly` are `front_bpom_md`, `wrap_front_bpom_md`, `wrap_bpom_qr` and no others; no dual layout has a `bpom_md` slot on the back panel (no front/back duplication).
  - `everySlotFitsInsideItsPanel`: `x + w <= 100` and `y + h <= 100` for every slot.
- [ ] **Step 2: Run** `npx vitest run src/features/flatprint/layouts`. Expected: FAIL (modules missing).
- [ ] **Step 3: Implement** `types.ts` (as above), the three JSON files (`version: 1`) and `index.ts`.
- [ ] **Step 4: Run** the same command and `npm run build`. Expected: PASS and a clean build.
- [ ] **Step 5: Commit** `"flat print: types and layout files pinned to the coordinate maps"`.

### Task 2: Plates build script, optimized plates, manifest

**Files:**
- Create: `fms-web/scripts/build-plates.mjs`, `fms-web/public/plates/{velo,loka,teya}/*.webp` (generated), `fms-web/src/features/flatprint/plates/plates.manifest.json` (generated), `fms-web/src/features/flatprint/plates/index.ts`
- Modify: `fms-web/package.json` (devDependency `sharp`, script `"build:plates": "node scripts/build-plates.mjs"`)
- Test: `fms-web/src/features/flatprint/plates/plates.test.ts`

**Interfaces (Produces, `plates/index.ts`):**
```ts
export interface PlateFile { path: string; width: number; height: number; sha256: string; source_sha256: string }
export interface PlateEntry { brand: Brand; flavor_code: string; layout_family: string; status: "MOCK" | "FINAL";
  files: { front?: PlateFile; back?: PlateFile; wrap?: PlateFile } }
export function getPlate(brand: Brand, flavorCode: string): PlateEntry | undefined;
export function plateUrl(file: PlateFile): string;   // `/plates/${file.path}`
export const PLATES: readonly PlateEntry[];
```
Flavor codes and source files (`assets/products/flat-print/<brand>/`), output `public/plates/<brand>/<flavor_code lower>_<panel>.webp`:
- VELO (`POP_ART_POUCH_V1`): `CHEESE` = `cheese_{front,back}.jpeg`, `SALT_PEPPER` = `salt_pepper_*`, `SEAWEED` = `seaweed_*`, `BBQ` = `bbq_*`.
- LOKA (`BATIK_WHITE_GROUND_V1`): `ORIGINAL` = `original_*`, `JAGUNG_BAKAR` = `jagung_*`, `RENDANG` = `rendang_*`, `KERAK_TELOR` = `kerak_telor_*`, `DAUN_JERUK` = `daun_jeruk_*`.
- TEYA (`WRAP_LABEL_PET_V1`, panel `wrap`): `APPLE_TEA` = `Gemini_Generated_Image_e2cd89003f8944af.jpeg`, `LYCHEE` = `…(1).jpeg`, `HONEY_LEMON` = `…(2).jpeg`, `UNSWEETENED_JASMINE` = `…(3).jpeg`, `JASMINE_ORIGINAL` = `…(4).jpeg`.
All entries `status: "MOCK"`.

- [ ] **Step 1: Write the failing test** `plates.test.ts`:
  - `hasAllFourteenFlavorsAndTwentyThreePlates`: `PLATES` has 14 entries (Velo 4, Loka 5, Teya 5) and 23 files (9 dual × 2 + 5 wrap); every entry's `layout_family` is a known layout family.
  - `everyPlateFileExistsAndMatchesItsManifestRecord`: for each file, read `public/plates/<path>` (`node:fs`), compute sha256 and compare to `sha256`; read the width and height from the WebP header (`RIFF`/`VP8 `/`VP8L`/`VP8X` chunk; or via `sharp` metadata if already a devDependency) and compare.
  - `aspectMatchesTheLayoutGeometry`: dual plates are `0.75 ± 0.005`, wraps are `2.333 ± 0.01`.
  - `lookupAndUrl`: `getPlate("TEYA", "LYCHEE")?.files.wrap` exists; `getPlate("LOKA", "NOPE")` is `undefined`; `plateUrl` of `loka/original_front.webp` is `/plates/loka/original_front.webp`.
- [ ] **Step 2: Run** `npx vitest run src/features/flatprint/plates`. Expected: FAIL.
- [ ] **Step 3: Implement** `scripts/build-plates.mjs`: takes `--src` (default `../assets/products/flat-print`), reads the table above, converts each source with `sharp` to `webp` at quality 82 keeping the pixel size, writes the output tree, records width, height, sha256 of the output and `source_sha256` of the source, and writes the manifest JSON (stable key order, sorted entries). `index.ts` imports the manifest. Add `sharp` as a devDependency (`npm i -D sharp`).
- [ ] **Step 4: Run** `npm run build:plates` then `npx vitest run src/features/flatprint/plates` and `du -sh public/plates`. Expected: PASS; total under about 10 MB.
- [ ] **Step 5: Commit** the script, the `public/plates` files, the manifest, `package.json` and `package-lock.json`: `"flat print: optimized plates and manifest"`.

### Task 3: Pure helpers (format, markup, fit, nutrition)

**Files:**
- Create: `fms-web/src/features/flatprint/format.ts`, `textMarkup.ts`, `fitText.ts`, `handlingLabels.ts`
- Test: `format.test.ts`, `textMarkup.test.ts`, `fitText.test.ts` (same folder)

**Interfaces (Produces):**
```ts
// format.ts
export const QR_MAX_CHARS = 300;
export function isDomestic(market: Market): boolean;                       // market === "DOMESTIC_ID"
export function ean13(gtin: string | null): { ok: true; digits: string } | { ok: false; reason: "MISSING" | "NOT_13" | "BAD_CHECK" };
export type NutritionColumn = "per_100" | "per_serving" | "akg_pct";
export function nutritionColumns(market: Market): NutritionColumn[];       // domestic ["per_serving","akg_pct"], export ["per_100","per_serving"]
export function pickLang(text: Localized, languages: Lang[]): { lang: Lang; text: string }[]; // in `languages` order, skipping missing
// textMarkup.ts
export interface TextSegment { text: string; bold: boolean }
export function segmentMarkup(text: string): TextSegment[];                // "**x**" marks bold; unmatched "**" stays literal text
// fitText.ts
export function fitFontSize(o: { start: number; floor: number; step: number; fits: (size: number) => boolean }): { size: number; overflow: boolean };
// handlingLabels.ts
export const HANDLING_LABELS: Record<string, Localized>;                  // RESEAL, DRY_PLACE, BIN, COLD, SHAKE
```

- [ ] **Step 1: Write the failing tests:**
  - `ean13`: `"8991234567893"` ok if its check digit is right (compute one valid example in the test with the mod-10 rule); `null` → `MISSING`; 14 digits → `NOT_13`; 12 digits → `NOT_13`; letters → `NOT_13`; 13 digits with a wrong check digit → `BAD_CHECK`. Also reuse `isValidGtin` from `../../lib/gtin` only for the check, so the two agree.
  - `nutritionColumns`: `DOMESTIC_ID` and `EXPORT_SG` as above. `isDomestic("EXPORT_SG")` false. `pickLang({id:"a",en:"b"}, ["en","id"])` gives en then id; a missing language is skipped.
  - `segmentMarkup("Cassava, **Coconut**, salt")` = three segments with the middle bold; `"a **b"` (unmatched) = one non-bold segment `"a **b"`; `"<b>x</b>"` is returned as literal text (no parsing); empty string gives `[]`.
  - `fitFontSize`: `fits` true from size 8 down: `start 12, floor 6, step 0.5` returns size 8, `overflow false`; `fits` never true returns size 6 and `overflow true`; `fits` true at start returns start.
- [ ] **Step 2: Run** `npx vitest run src/features/flatprint`. Expected: FAIL for the new files.
- [ ] **Step 3: Implement** the four files. `HANDLING_LABELS` text is plain (id/en), for example `RESEAL`: `{id:"Tutup rapat setelah dibuka", en:"Reseal after opening"}`, `DRY_PLACE`: `{id:"Simpan di tempat sejuk dan kering", en:"Store in a cool, dry place"}`, `BIN`: `{id:"Buang sampah pada tempatnya", en:"Dispose of properly"}`, `COLD`: `{id:"Simpan dalam lemari pendingin", en:"Keep chilled"}`, `SHAKE`: `{id:"Kocok sebelum diminum", en:"Shake well before drinking"}`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `"flat print: pure helpers"`.

### Task 4: Vector EAN-13 and QR components

**Files:**
- Create: `fms-web/src/features/flatprint/Ean13Bars.tsx`, `QrMatrix.tsx`
- Modify: `fms-web/package.json` (dependency `bwip-js`)
- Test: `fms-web/src/features/flatprint/barcodes.test.tsx`

**Interfaces:**
- Consumes: `ean13`, `QR_MAX_CHARS` from `format.ts`; `PreviewWarning` from `types.ts`.
- Produces:
  ```tsx
  export default function Ean13Bars(props: { digits: string }): JSX.Element;          // data-testid="ean13-svg"
  export default function QrMatrix(props: { payload: string }): JSX.Element;          // data-testid="qr-svg"
  ```
  Both render an `<svg>` string produced by `bwip-js` `toSVG` (`bcid: "ean13"` with `includetext: true`; `bcid: "qrcode"` with `eclevel: "M"`) inside a wrapper `div` that fills its parent, `svg` set to `width: 100%; height: 100%` with `preserveAspectRatio`. They are default exports so Task 5 can `React.lazy` them. Callers validate first; these components assume valid input and render nothing for an empty string.

- [ ] **Step 1: Install** `npm i bwip-js` and confirm `node -e "console.log(typeof require('bwip-js').toSVG)"` prints `function`.
- [ ] **Step 2: Write the failing tests** (`await screen.findByTestId` because the components are used lazily later, but here they are imported directly):
  - `Ean13Bars digits="8991234567893"` (a valid number) renders an `svg` with at least one `path` or `rect`, and the digits appear as text.
  - `QrMatrix payload="https://example.test/x"` renders an `svg` with a path.
  - `QrMatrix payload="<script>alert(1)</script>"` renders an `svg` and `container.querySelector("script")` is `null`.
  - An empty `digits` or `payload` renders nothing.
- [ ] **Step 3: Run** `npx vitest run src/features/flatprint/barcodes.test.tsx`. Expected: FAIL.
- [ ] **Step 4: Implement** both components (compute the SVG with `useMemo`; the single `dangerouslySetInnerHTML` carries a comment naming `bwip-js` as its only source and the callers' validation).
- [ ] **Step 5: Run** the test, `npx eslint .` and `npm run build`. Expected: PASS, clean.
- [ ] **Step 6: Commit** `"flat print: vector EAN-13 and QR"`.

### Task 5: Slots and `<FlatPrintPreview />`

**Files:**
- Create: `fms-web/src/features/flatprint/FlatPrintPreview.tsx`, `slots.tsx`, `NutritionTable.tsx`, `useFitText.ts`, `flatprint.css`
- Test: `fms-web/src/features/flatprint/FlatPrintPreview.test.tsx`, `fms-web/src/features/flatprint/print.test.ts`

**Interfaces:**
- Consumes: Task 1 types and `getLayout`; Task 2 `getPlate`, `plateUrl`; Task 3 helpers; Task 4 components (`React.lazy` with a `Suspense` fallback of `null`).
- Produces:
  ```tsx
  export interface FlatPrintPreviewProps { payload: FlatPrintPayload; mode: Mode; showGuides?: boolean; expectedPlantCode?: string; onWarnings?: (w: PreviewWarning[]) => void }
  export default function FlatPrintPreview(props: FlatPrintPreviewProps): JSX.Element;
  export function useFitText(ref: RefObject<HTMLElement | null>, o: { start: number; floor: number; step: number; deps: unknown[] }): { size: number; overflow: boolean };
  ```
- Rendering rules:
  - Root `div.fp-root.fp-print-root` with `data-mode`. Dual layouts show two `div.fp-panel` (front, back) side by side; the wrap shows one. Each panel is a `container-type: size` box with the panel's aspect ratio, a plate `<img alt="">` filling it, and each slot as an absolutely positioned `div[data-slot-id]` at `left/top/width/height` in percent. Text sizes use `cqw` units.
  - Slot content by `bind`, in the primary languages of `4_market_region.languages`:
    - `halal_badge`: only if `show_halal_front`; a neutral text badge `HALAL` plus `Halal Cert. <halal_cert_id>` (the official emblem is a later asset; note this in a code comment).
    - `bpom_md`, `bpom_qr`, SNI text: only when `isDomestic(market)` **and** the value is present; otherwise not rendered at all. Domestic with a missing value renders a dashed `MISSING: <field>` placeholder and a `MISSING_FIELD` warning.
    - `net_weight` / `net_volume`: the display string from `3_pack_size`.
    - `nutrition`: `NutritionTable` with the columns from `nutritionColumns(market)`, serving size and `servings_per_pack`, the row labels in the primary language; no rows → `MISSING`.
    - `ingredients`: `segmentMarkup` of `ingredients_text` per language, then a bold line `Mengandung: …` (id) or `Contains: …` (en) from `allergens_bold`; plus the shared-line statement from `1_plant.shared_line_allergens`.
    - `manufacturer`: `1_plant` name and address lines, `Halal Cert.` is **not** repeated here; on Export, `Imported & Distributed by <importer>` and `Product of Indonesia` (`product_of`); a missing importer on Export is `MISSING` + warning.
    - `handling_care`: the `HANDLING_LABELS` text for each code (an unknown code is shown as the code with an `UNKNOWN_HANDLING_CODE` warning) and `consumer_care`.
    - `inkjet`: `proof` shows `KODE PRODUKSI <kode_produksi>` and `BEST BEFORE <best_before>`; `press` leaves it white and empty.
    - `scan_strip`: SNI text (domestic only), `Ean13Bars` and, on Domestic, `QrMatrix`. `barcode_sni`: `Ean13Bars` and SNI text (domestic only). `ean13(gtin)` not ok → a red `GTIN not EAN-13` mark in place of the bars and a `GTIN_NOT_EAN13` warning. A QR payload over `QR_MAX_CHARS` → `QR_PAYLOAD_TOO_LONG` warning and no QR.
    - `ingredients_mfg` (wrap): ingredients, then manufacturer block, then handling and care, in one slot.
  - Fit: each text slot uses `useFitText` (start from the slot's base size, floor at 55% of it, step 3%); when it still overflows, the slot gets a red outline and an `OVERFLOW` warning.
  - Marks: `spec_status !== "ACTIVE"` shows a diagonal `DRAFT — NOT FOR PRESS` overlay; `sample` shows `SAMPLE DATA`; both in both modes.
  - `showGuides` outlines every slot and shows its id.
  - `expectedPlantCode` set and different from `1_plant.plant_code`: the `manufacturer` / `ingredients_mfg` slot is not drawn, a red `PLANT_CODE_MISMATCH` banner replaces it, and the warning is raised.
  - An unknown `layout_family` or a missing plate renders an error `Alert`, never a blank page.
  - `onWarnings` is called whenever the computed warning list changes (compare by content).
- CSS (`flatprint.css`, imported by the component): `.fp-root` layout, `@media print { body * { visibility: hidden } .fp-print-root, .fp-print-root * { visibility: visible } .fp-print-root { position: absolute; inset: 0 } .fp-no-print { display: none } }` and `@page { size: landscape; margin: 8mm }`.

Test fixture: a `payload()` helper in the test builds a complete Loka/Domestic payload (`LOKA`, `BATIK_WHITE_GROUND_V1`, `ORIGINAL`, plant `TNG`, a valid EAN-13, `bpom_md: "BPOM RI MD 000000000000"`, `sni_standard_back: "SNI 01-4305-1996"`, a QR payload, nutrition with two rows, ingredients with one `**marker**`), with overrides for Velo, Teya and Export.

- [ ] **Step 1: Write the failing tests** (`FlatPrintPreview.test.tsx`; await lazy barcodes with `findByTestId`):
  - `proofStampsTheInkjetWindow`: `mode="proof"` shows `KODE PRODUKSI` and the value and `BEST BEFORE`; `mode="press"` has `[data-slot-id="back_inkjet_box"]` present and empty.
  - `exportDropsEveryDomesticMarkEvenIfThePayloadCarriesThem`: `market: "EXPORT_SG"` with `bpom_md`, `sni_standard_back` and `bpom_qr_payload` all set: no text `BPOM RI MD`, no `SNI`, no `qr-svg`, no `front_bpom_md` slot element; the `ean13-svg` and `Product of Indonesia` and `Imported & Distributed by` are present; nutrition shows the per-100 column header.
  - `domesticShowsTheMarksAndPerServingColumns`: `BPOM RI MD`, `SNI 01-4305-1996`, `qr-svg`, `ean13-svg`, per-serving and AKG headers.
  - `teyaWrapRendersOnePanelWithItsSlots`: the Teya wrap has one `.fp-panel` and `wrap_bpom_qr` only on Domestic; Velo shows two panels.
  - `draftAndSampleMarksShowInBothModes`.
  - `guidesOutlineSlots`: `showGuides` shows `back_scan_strip` as text.
  - `badGtinShowsAnErrorAndNoBars`: 14 digits → `GTIN not EAN-13`, no `ean13-svg`, warning `GTIN_NOT_EAN13`.
  - `missingFieldsAreVisible`: Domestic with `bpom_md: null`, no nutrition rows and Export with `importer: null` each show `MISSING` and raise `MISSING_FIELD`.
  - `unknownHandlingCodeWarns`.
  - `overflowIsReported`: stub `HTMLElement.prototype.scrollHeight` / `clientHeight` (via `Object.defineProperty`) so a text slot never fits; expect an `OVERFLOW` warning for it and the font size at the floor (read the inline `font-size` string).
  - `plantMismatchBlocksTheManufacturerBlock`: `expectedPlantCode="NGW"` with a `TNG` payload → banner, no manufacturer text, `PLANT_CODE_MISMATCH`.
  - `unknownFamilyShowsAnError`.
  - `allergenLineIsBold`: the `Contains:` / `Mengandung:` line is inside a `strong`; the `**` marker produces a `strong` and no literal `**`.
  - `print.test.ts`: reads `flatprint.css` and asserts it contains `@media print`, `@page`, `.fp-print-root` and `.fp-no-print`.
- [ ] **Step 2: Run** `npx vitest run src/features/flatprint`. Expected: FAIL for the new files.
- [ ] **Step 3: Implement** the files as described.
- [ ] **Step 4: Run** `npx vitest run src/features/flatprint`, `npx eslint .` and `npm run build`. Expected: PASS and clean.
- [ ] **Step 5: Commit** `"flat print: FlatPrintPreview with slots, modes, guides and print css"`.

### Task 6: Sample data and the layout lab

**Files:**
- Create: `fms-web/src/features/flatprint/samples/samples.ts`, `fms-web/src/features/flatprint/FlatPrintLab.tsx`, `fms-web/src/features/flatprint/FlatPrintLabPage.tsx`, `fms-web/flatprint-lab.html`, `fms-web/src/flatprint-lab-main.tsx`
- Modify: `fms-web/src/App.tsx` (lazy route `packaging/lab`, `ProtectedRoute requiredPermission="ITEM_VIEW"`), `fms-web/src/lib/navigation.ts` (entry "Packaging layout lab", path `/packaging/lab`, permission `ITEM_VIEW`, in the "Items & BOM" group), `fms-web/src/lib/navigation.test.ts`
- Test: `fms-web/src/features/flatprint/samples/samples.test.ts`, `fms-web/src/features/flatprint/FlatPrintLab.test.tsx`

**Interfaces:**
- Consumes: `FlatPrintPreview`, `PLATES`, `ean13`, types.
- Produces (`samples.ts`):
  ```ts
  export const SAMPLE_PLANTS: Record<string, { plant_code: string; name: string; address_lines: string[]; halal_cert_id: string }>; // TNG, NGW, SMK, BJM, MKS
  export const SAMPLE_SIZES: Record<Brand, { code: string; display: string; servings: number }[]>;
  export const SAMPLE_FLAVORS: Record<Brand, { code: string; name: string }[]>;  // exactly the manifest's flavors
  export function sampleGtin(brand: Brand, flavorIndex: number, sizeIndex: number): string;          // valid EAN-13, unique per combination
  export function buildSamplePayload(o: { brand: Brand; flavorCode: string; sizeCode: string; market: Market; plantCode: string; kodeProduksi?: string; bestBefore?: string }): FlatPrintPayload;
  ```
  Sizes from the maps: Velo `25 g`/1, `65 g`/2, `160 g`/5; Loka `30 g`/1, `60 g`/2, `180 g`/6; Teya `250 mL`/1, `450 mL`/2, `1.5 L`/6 (Teya uses `net_volume_display`, the others `net_weight_display`). Every sample payload has `sample: true`, `spec_status: "DRAFT"`, clearly fake text (`SAMPLE ingredients …`), and fake `bpom_md` such as `BPOM RI MD 000000000000`. Export market `EXPORT_SG` adds a sample importer and `Product of Indonesia`, and nulls the domestic values.
- `FlatPrintLab.tsx`: `export default function FlatPrintLab(): JSX.Element`, no router, API or store use. Controls: brand, flavor, size, market (Domestic / Export SG), plant, mode (proof/press), guides toggle, a Print button (`window.print()`, marked `fp-no-print`), and a list of the current `PreviewWarning`s. `FlatPrintLabPage.tsx` wraps it with a page heading for the app route. `flatprint-lab.html` + `flatprint-lab-main.tsx` mount `FlatPrintLab` with the MUI theme and no auth, for visual checks on the dev server only (it is not part of the production build, which uses `index.html`).

- [ ] **Step 1: Write the failing tests:**
  - `samples.test.ts`: `SAMPLE_FLAVORS` flavor codes equal the manifest's per brand; all `sampleGtin` values over all brands × flavors × sizes are valid EAN-13 (`ean13(...).ok`) and unique; `buildSamplePayload` for every brand × flavor × size × market × plant gives a payload whose `layout_family` matches the plate's, `sample` true, and, for `EXPORT_SG`, `bpom_md`/`sni_standard_back`/`bpom_qr_payload` null and importer set; for `DOMESTIC_ID`, `bpom_md` set.
  - `FlatPrintLab.test.tsx`: renders with Loka / Original / Domestic; changing brand to Teya shows the wrap (one panel); switching mode to press empties the inkjet; the guides toggle shows slot ids; a size change updates the net weight text; the warnings list shows nothing for the default sample; the Print button calls `window.print` (spy).
  - `navigation.test.ts`: `paths(["ITEM_VIEW"], [])` includes `"/packaging/lab"`; update any existing expectation that pins the exact ITEM_VIEW menu.
- [ ] **Step 2: Run** `npx vitest run src/features/flatprint src/lib`. Expected: FAIL.
- [ ] **Step 3: Implement** the files and routes.
- [ ] **Step 4: Run** `npx vitest run src/features/flatprint src/lib`, `npx eslint .`, `npm run build`. Expected: PASS, clean.
- [ ] **Step 5: Commit** `"flat print: sample data and layout lab"`.

### Task 7: Slice check, with a visual check of the plates

- [ ] **Step 1:** `npx vitest run`, `npx eslint .`, `npm run build`. Expected: all pass, except the two old tests that time out under full-suite load on `main` (`ShiftsPage` "allows creating a shift…", `WorkOrderExecution` "starts a released order…"); re-run each alone to confirm they pass.
- [ ] **Step 2: Visual check.** Start the dev server (`npm run dev`) and open `http://localhost:5174/flatprint-lab.html` in the built-in browser. For each brand (Velo Cheese, Loka Original, Teya Apple Tea) look at Domestic and Export in `proof` mode with guides on, then `press`. Confirm: every slot sits inside its white knockout or clear zone; no text is cut off (no red overflow outline); Export shows no BPOM, SNI or QR; the barcode bars are readable; the draft and sample marks show. Capture a screenshot per case and save them under the scratchpad. Any slot that is off its knockout is a layout file bug (fix the percentages only if the coordinate maps are wrong, and say so to the user, because the maps are the source of truth).
- [ ] **Step 3:** If Docker is running, `docker compose build pms-web` (or the compose service name for the web) to confirm `sharp` and the plates do not break the web image build. If Docker is not running, say so.
- [ ] **Step 4:** Report to the user: the screenshots, any slot that needed a change, and that the Halal mark is a text placeholder until the official emblem file is supplied.
