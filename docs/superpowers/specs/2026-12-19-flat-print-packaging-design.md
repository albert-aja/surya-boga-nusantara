# Flat Print Packaging (Hybrid Compositor) — Design

Date: 2026-12-19. Status: draft for approval.

## Intent and why
Every pack the factory makes (Velo chips, Loka chips, Teya bottled tea) must carry the right art, regulatory marks, plant address, nutrition and lot code. A wrong pack is a recall. Today nothing in the system knows what is printed on a pack. This work adds a reusable `<FlatPrintPreview />` that draws the exact flat print from data, and uses it in four places so the floor and QA can **see and check** the pack before it runs:

1. **SKU / Packaging Spec** — edit and preview a spec, switch Domestic ID / Export and pack weight live.
2. **Packaging Conversion run** — the work order that makes the printed packaging, with the art it prints.
3. **Packing line Match Gate** — a check that the packaging lot loaded on the line carries the art the batch needs (`PACKAGING_MATCH_VERIFIED` / `PACKAGING_MISMATCH_BLOCK`).
4. **Batch Compliance Dossier** — a frozen, versioned proof of the pack for one finished lot.

Sources: the prototype `loka_hybrid_flat_print_compositor.html` (visual reference and sample master data), the coordinate maps saved in `docs/domain/packaging-coordinate-maps.md` (authoritative for slots), the plates in `assets/products/flat-print/`, and the food pivot design (`2026-12-17-food-factory-pivot-design.md`: craft packaging, trace, compliance, dossiers).

## Goals
- One renderer for all three brands, driven by data and a versioned layout file per `layout_family`.
- The **server is the authority**: it resolves the 5-layer payload, checks the plant and market rules, and signs a content hash. The web only draws what it is given.
- A pack proof that can be frozen into the batch dossier and redrawn later exactly as it was.
- A deterministic match gate that stops a wrong-art packaging lot from being packed or released.

## Non-goals
- Retail, storefront, catalog or any e-commerce surface.
- Filing with BPOM, OSS, SIHALAL or e-Reg, or any label approval by an authority. We store and check; we do not file.
- Editing art, generating art, die-lines, imposition, colour management, or server-side PDF.
- Benza and Mooyo (their plates are in `assets/products/flat-print/`, but no coordinate maps were given). The renderer is built so a brand is added with a layout file and plates only.
- The rest of the CPPOB/SJPH dossier (trace, CIP, changeover, QC sections). This work creates the snapshot frame and its first section only.

## Anti-goals (a failure even if it works)
- Domestic-only marks (`BPOM RI MD`, BPOM QR, SNI) appearing on an Export pack.
- A pack proof that shows another plant's address than the plant that makes the lot.
- Sample or draft regulatory values that look like real ones.
- Any raster barcode or QR. Vectors only.

## Constraints
- Stack as is: Spring Boot modular monolith (ArchUnit boundaries, append-only Flyway migrations from `V47`), React 19 + MUI 9 web, approvals engine, engine rules (`com.pms.engine`), existing `pack.pack_check` and release blockers.
- Factory-only operational UI. Permissions follow the existing pattern (`*_VIEW`, `*_MANAGE`, per-factory scope on reads).
- Web build context: check `fms-web/Dockerfile` before deciding where plate images live. Files outside `fms-web/` may not reach the image.
- The working tree has the user's uncommitted asset move (`assets/products/loka` and `velo` into `flat-print/`, plus a new `mock/` folder). We read from `assets/products/flat-print/` and do not commit that move for the user.

## Approaches
- **A. Specs in the database as versioned, approved JSON; layouts and plates in the repo; the backend resolves the proof (picked).** QA/RA own the data, every change has an approval trail, lots and work orders can pin a spec version, snapshots are possible. Cost: a new backend module and data entry for 42 SKU specs per market (Velo 4×3, Loka 5×3, Teya 5×3).
- B. Everything in the repo as files (specs as JSON in git). Cheapest, no backend. But no approval trail in the system, no lot or work-order pinning, nothing to freeze into a dossier. Fails goals 2–4.
- C. A generic HTML template engine stored in the database. Flexible, but it recreates the prototype's layout logic in data and invites drift from the coordinate maps. An anti-goal.

Inside A, how the renderer lays out: absolutely positioned HTML slots in percent, with text sized in container-query units (`cqw`), over the plate `<img>`. Chosen over SVG `foreignObject` because print fidelity in Chromium is better and text wrapping is native.

## Parts

### 1. Plates and layouts (web, in the repo)
- **Plates:** 23 files, 1728×2304 (3:4) for Loka (5 flavors) and Velo (4) with a front and back each, and 2986×1280 (21:9) wraps for Teya (5). They are 1.4–2.9 MB `.jpeg`, so the web gets optimized copies (`webp`) built by a script from `assets/products/flat-print/`. A `plates.manifest.json` maps `(brand, flavor_code)` to files, size, `layout_family`, `status` (`MOCK` now, `FINAL` later) and a sha256.
- **Teya flavor mapping** (read from the printed names): no suffix = Apple Tea, `(1)` = Lychee, `(2)` = Honey Lemon, `(3)` = Unsweetened Jasmine, `(4)` = Jasmine Original.
- **Layouts:** `layouts/{layout_family}.json` with `layout_family`, `version`, plate geometry and `slots[]` (`id`, `panel`, `x`, `y`, `w`, `h`, `bind`, `domesticOnly`). Three families from the coordinate maps: `POP_ART_POUCH_V1` (Velo), `BATIK_WHITE_GROUND_V1` (Loka), `WRAP_LABEL_PET_V1` (Teya). The earlier kickoff name `RADIAL_FOIL_V1` for Velo is dropped; the newer maps win.
- A test pins every slot to the coordinate table, and checks that domestic marks sit only where the table puts them (no front/back duplication).

### 2. The renderer
`<FlatPrintPreview payload layout mode showGuides />`, pure and with no fetching.
- `mode="proof"` stamps `Kode Produksi` and `Best Before` into the inkjet slot. `mode="press"` leaves it white. `showGuides` draws slot outlines and ids.
- Vectors: **`bwip-js`** for EAN-13 and QR as SVG (one library, built-in check digit), loaded lazily. A GTIN that is not 13 digits with a valid check digit (for example a 14-digit case GTIN) is shown as an error mark, never as a bar; retail packs carry EAN-13, and ITF-14 is out of scope.
- Text that does not fit a slot shrinks to a floor size and then raises an overflow warning (shown in the guide overlay and returned to the screen), because cut-off regulatory text is a defect.
- Ingredients use a markup-free `**bold**` marker for allergens, parsed to `<strong>`. No raw HTML anywhere.
- **Defense in depth:** the renderer will not draw a `domesticOnly` slot unless `market` is `DOMESTIC_ID`, even if the payload carries the data.
- Print: `@media print` and `@page` sized to the plate; a Print button on each screen. "PDF export" is the browser's Save as PDF. A draft or mock proof prints a diagonal `DRAFT — NOT FOR PRESS` mark.

### 3. Packaging spec (backend, new `packaging` module)
- **Identity:** one spec per finished SKU item (each pack size is its own item) and market (`DOMESTIC_ID`, `EXPORT_SG`, …). Versioned: `DRAFT → IN_REVIEW → ACTIVE → SUPERSEDED / RETIRED` (the BOM module's names), effective-dated, approved by the existing approval engine (new document type `PACKAGING_SPEC`, maker ≠ checker).
- **Content (layers 2–4, JSON):** brand, flavor code and names, `layout_family`, ingredients per language with allergen markers, allergen list, nutrition values as entered (lab values; the system does not compute %AKG), serving size, `servings_per_pack`, `net_weight_display` or `net_volume_display`, handling icons, consumer care, languages, SNI text, `bpom_qr_payload` (Domestic), and for Export the importer line.
- **Not duplicated:** `bpom_md` and the Halal flag come from the existing compliance data (`compliance.item_release_rule.bpom_reg_no`, `compliance.item_compliance.halal_required`); the GTIN comes from `item.item.gtin`. The spec never stores its own copy.
- **Printed packaging link:** the spec names the printed-packaging item (`item.kind = PACKAGING`) that carries this art.
- **Plant print profile (layer 1):** one per factory (1:1): `plant_code` (unique; TNG, NGW, SMK, BJM, MKS today), address lines, postal code, Halal certificate id and the shared-line allergen statement. `plant_code` is its own value; it normally equals `org.factory.code` but is never assumed to. Today `org.factory` has only `code`, `name` and `address`. A wrong address or Halal id is a regulatory error, so the profile is versioned and approved through the approval engine like a spec (document type `PLANT_PRINT_PROFILE`).
- **Proof resolver:** `GET /api/v1/packaging/specs/{id}/proof?factoryId=&lotId=` returns the 5-layer payload (`1_plant … 5_live_overprint`), `layout_family` + version, plate id, warnings, `contentHash`, and `specStatus`. The plant is the factory that makes the lot: for a lot with a producing work order, that work order's factory; for a received lot, the receiving factory. When `lotId` is given, a `factoryId` that differs is refused. It refuses with `PLANT_PRINT_PROFILE_MISSING` when that factory has no active profile, `PLANT_CODE_MISMATCH` when a requested `plantCode` is not that factory's, On Export the proof returns `null` for `bpom_md`, `sni_standard_back` and `bpom_qr_payload` whatever is stored, and saving an Export spec that carries them is refused with `EXPORT_MARKS_PRESENT`. Layer 5 comes from the lot: `Kode Produksi` = lot number, `Best Before` = lot expiry.
- **Sample data:** the prototype's Halal IDs and BPOM numbers are samples. The seed loads them as `DRAFT` specs flagged `SAMPLE`; a proof of a non-`ACTIVE` spec carries the draft mark and cannot be snapshotted.

### 4. Pinning and packaging lots (backend)
- **Pinning is new.** Work orders pin only the BOM and routing versions at release today; profiles are looked up when a check runs, not pinned. This work adds a spec pin (new table, written at release): a conversion work order (output = a printed-packaging item) and a packing work order (output = a finished SKU) each pin the `ACTIVE` spec for their output at that moment.
- **Conversion work orders need a rule change.** Work orders and production plans accept only `FINISHED_GOOD` and `SEMI_FINISHED` outputs today. P3 widens this to `PACKAGING`, so printed packaging made in-house is an ordinary work order with a BOM and routing (film or bottle, ink, a print step). That keeps lot lineage and scrap working. No separate conversion module. Supplier-printed packaging is supported too, through the lot art record below.
- **Packaging lots carry their art:** `packaging.lot_spec(lot_id, spec_version_id, plant_code, source)`, where `plant_code` is the plant the art was printed **for** (not where it was received). It is written when a conversion work order outputs a lot, or by QA for supplier-printed packaging.
- **Module boundaries:** `packaging` reaches `wo`, `packing`, `item`, `compliance` and `org` only through new `platform.*` seams (as `OutputReleaseGate` and `LotReleaseBlocker` already do), and the ArchUnit rules get no exceptions. `wo` calls the seam to pin a spec and to record lot art; `packing` calls it to read expected and loaded art; `dossier` reads packing checks and proofs through seams.

### 5. Match gate (backend + web)
- A new threshold engine rule `PACKAGING_MATCH` and a third pack check type, recorded on the finished lot like the net weight and MAP checks. Input: the packaging lot(s) the operator scans or selects at the line, since what is loaded can differ from what was issued (a new `POST /api/v1/packing/lots/{lotId}/checks/packaging-match` with `packagingLotIds[]`). Expected: the spec pinned on the packing work order. A scanned lot that the work order was never issued is reported as `LOT_NOT_ISSUED_TO_WO`.
- It compares spec version, brand, flavor, pack size, market and `plant_code`, and returns every difference as a reason code (`SPEC_VERSION_OLD`, `FLAVOR_MISMATCH`, `PACK_SIZE_MISMATCH`, `MARKET_MISMATCH`, `PLANT_MISMATCH`, `NO_ART_RECORDED`). Flags: `PACKAGING_MATCH_VERIFIED` (INFO), `PACKAGING_MISMATCH_BLOCK` (BLOCK).
- **The check is mandatory for any item that has an `ACTIVE` packaging spec** (no extra setting): QA release stays blocked until a passing `PACKAGING_MATCH` exists, through the existing pack-check release blocker. Items with no spec are unaffected. The migration widens `pack.pack_check.check_type`. The rule has no tunable params; how the engine runs a param-less rule (for example against a fixed built-in profile) is left to the builder.
- Screen: the **Pack & release** tab on the Lot page. It also delivers the net weight and MAP forms that food-screens slice 5 had planned, so that slice is folded into this one. It shows the expected art and the loaded art side by side, with the flag chips.

### 6. Batch compliance dossier snapshot (backend + web)
- New `dossier` module: `dossier.snapshot(id, lot_id, version, sections jsonb, content_hash, created_by, created_at)`, append-only; regenerating makes version n+1. Section `PACKAGING_PROOF` holds the resolved proof payload, the spec version, layout version, plate sha256, the match check trace id and the Kode Produksi / Best Before stamped.
- The dossier page redraws `<FlatPrintPreview mode="proof">` from the **stored** payload, never from live data, so a later spec change cannot alter an old proof. It shows the hash.
- Only a lot whose spec is `ACTIVE` and whose latest match check passes can be snapshotted. An item with no packaging spec has no packaging proof and no snapshot.
- Other dossier sections (trace, CIP, holds, release record) come later and add sections to the same frame.

## Screens
- **SKU / Packaging Spec** (new tab on the item page and a Packaging menu): spec list per SKU, edit a `DRAFT`, submit for approval, live preview with Domestic/Export and pack-size switch, mode toggle, guide overlay, Print.
- **Conversion run:** on the work order page, when the output item has a spec: the pinned spec, the `press` preview, planned vs. actual output and scrap.
- **Pack & release tab:** above.
- **Dossier:** `/lots/:id/dossier` with the snapshot list and the proof view.
- **Layout lab** (permission `PACKAGING_VIEW`): all three brands from fixtures with guides on, for tuning slots.

## Delivery order (each its own plan)
1. **P1 Renderer, plates, layouts, layout lab** (web only, fixtures).
2. **P2 Packaging spec, plant print profile, approval, proof API, SKU screen.**
3. **P3 Spec pinning, packaging lot art, conversion run screen.**
4. **P4 Match gate, pack-check type, blocker, Pack & release tab.**
5. **P5 Dossier snapshot frame, `PACKAGING_PROOF` section, dossier page.**
The remaining food-screens slices (intake, make, cold chain, compliance and profiles) resume after P5; slice 5 is absorbed by P4.

## My calls (not yet confirmed)
- The 23 plates are proof-grade mock art (`status: MOCK`), not press art; the manifest lets real art replace them.
- `Kode Produksi` is the lot number; `Best Before` is the lot expiry.
- The BPOM QR content is entered by RA as text in the spec; we render it and do not build it.
- Spec data is org-wide to manage, per-factory scope to read a proof.
- One spec per SKU item and market; no per-country Export variants beyond the market code.
- Plate images are committed as optimized `webp` into `fms-web/public/plates/`, built by a script.
- "PDF export" = browser print.

## Settled after the builder check (2026-12-19)
- Both packaging paths are in scope: printed in-house (needs the work-order output rule widened) and supplier-printed.
- Match gate input is what the operator scans, cross-checked against what was issued.
- The producing plant is the factory of the producing work order (receiving factory for received lots); a lot's printed-for plant comes from `lot_spec`.
- The plant print profile is versioned and approved, like a spec.
- Retail GTINs must be EAN-13; the 42 SKU items do not exist yet and the dev seed creates them, one spec per item and market.

## Left to the builder
Table and column names, DTO shapes, the form layout of the spec editor, the text-fit algorithm, the diff of two proofs, how the dev seed creates the 42 SKU items and loads their sample specs, and the exact set of pack-check release settings.
