# Food Factory Pivot — Design

Date: 2026-12-17. Status: draft for approval.

## Intent and why
Surya Boga Nusantara runs a **factory-processed food** plant (snacks, dairy, beverages, sauces, ferments, pickles, chocolate, processed meat/seafood, canned/RTE). The existing code base (`fms-backend`, `fms-web`, `fms-mobile`) is a generic, tested production/warehouse system that was aimed at a furniture factory. We keep that base and add deterministic food-science rules on top. Source rules: the two pasted documents "Food Factory Formulas & Process Rules" and "Project Kickoff Prompt" (user, 2026-12-17).

## Goals
- One tracked flow: Buy → Receive+QC → Formulate → Process → Packaging (buy or craft) → Pack (retail and/or bulk) → Cold-chain stock with FEFO, with forward/backward lot trace.
- Operators log readings; backend computes outcome and raises named flags. No manual math.
- Every rule run writes an immutable `CalculationTrace` (inputs, steps, profile version, derived metrics, cost impact, flags).
- Rule parameters live in versioned `ProcessProfile` / `FormulaConfig` rows, never in code.
- Factory cost only: material roll-up (ingredients + packaging) and operational loss cost (giveaway, scrap, discarded oil, quarantine, shrinkage).

## Non-goals / anti-goals
- No dispatch, shipments, freight, retail, e-commerce, selling price, profit/P&L.
- No kitchen/commissary "real food" prep.
- No link to the SMS store system. Failure if the product still assumes a store/customer system exists.
- No rewrite from scratch. Failure if tests or migration history are lost.

## Constraints
- Stack stays: Java/Spring Boot modular monolith, Postgres + Flyway, React web, Flutter mobile (offline, encrypted queue).
- Existing module boundaries are enforced by ArchUnit; new code must pass it.
- Migrations are append-only: new `V31+`; removals are new migrations, old ones stay.

## Approaches (picked: A)
- **A. Evolve in place** — cut out-of-scope parts, add `engine` package, grow food modules by vertical slice. Keeps 148 backend tests, 30 migrations, approvals, idempotency, offline mobile.
- B. Fresh repo, copy parts — clean names, but loses tests/history and risks copy errors.
- C. Engine-first standalone library — pure and testable, but no real flow for a long time and risks wrong API shape.
User picked A on 2026-12-17.

## Module map

| Area | Today | Food change |
|---|---|---|
| Platform: `iam`, `org`, `approval`, `notification`, `platform` (idempotency, numbering) | keep | keep; add food roles (QA, line lead) later |
| Items (`item`) | generic | add classes: ingredient, packaging material, intermediate/bulk, finished SKU (retail pack, bulk pack); allergen set; shelf-life and storage zone |
| Procurement (`procurement`) | PO, GRN | keep; GRN triggers intake checks |
| Intake QC (`qc`) | quality core | add AQL sampling, `a_w`/moisture check, standardization (Pearson/mass balance) as engine rules |
| Recipe (`bom`) | BOM | becomes recipe: Baker's %, batch scaling, brine, seasoning ratio |
| Production (`routing`, `wo`) | routing, WO exec | steps typed: mix, thermal, ferment, dry/bake/roast, fry, coat, CIP; each step may bind an engine rule |
| Packaging (new) | none | buy path (lots) and craft path (conversion run: film/sheet → pouches/cartons, scrap, lot genealogy) |
| Packing (new) | partly pallets | one batch → retail packs (cases) and/or bulk packs; net weight/giveaway, MAP/seal, QA release gate |
| Warehouse (`inventory`, pallets, putaway, transfers, counts) | keep | zones ambient/chilled/frozen/QA-hold; `Q10` decay + FEFO score |
| Trace | lot trace exists | full graph: RM lot + packaging lot → bulk batch → FG lot → case/pallet; recall propagation |
| Cost (`cost`) | actual costing | material roll-up + operational loss cost events |
| Reporting, planning, downtime/shifts | keep | add OEE |
| **Remove** | `shipping`/dispatch (`V22`), `integration` module and outbox/inbox use (`V26`, `V4`), `contracts/`, SMS price/margin parts, `ops/integration-verify-drill*`, runbook 04 | cut in step 1 |

## Engine design (new `engine` package)
Three reusable patterns, each a small interface plus rule implementations:
1. **Cumulative time-series:** `Q10` shelf-life decay, `PU`/`F0`, fermentation drift, cooling timers, frying TPM/FFA, drying curve.
2. **Threshold and recipe:** AQL, `a_w`, mass balance/Pearson, Baker's %, brine/nitrite, seasoning ratio, packaging conversion yield, CIP, net weight/giveaway, MAP, OEE, shrinkage.
3. **Graph and sequence:** allergen changeover matrix, lot traceability and quarantine propagation.

Rules: pure functions of (readings, profile version) → (metrics, flags). Persistence and cost impact happen outside the rule. Flag names are the ones listed in the pasted rules document.

## Build order
1. **Cleanup:** remove out-of-scope parts (above); green build and tests.
2. **Engine core:** `ProcessProfile`, `CalculationTrace`, the three pattern interfaces, ArchUnit boundary.
3. **Slice 1 (end to end):** receive flour lot → AQL + `a_w` → mix batch (Baker's %) → bake (moisture curve) → buy packaging → pack retail + bulk (net weight, MAP) → chilled/ambient stock with FEFO → trace back to flour lot.
   Slice 1 also includes: Halal cert gate on the flour and packaging lots, and BPOM batch metadata on the finished lot.
4. Further slices by rule family: Halal segregation, audit dossiers, thermal/cooling, ferment, frying, CIP, allergen, craft packaging, cold-chain `Q10`, OEE, loss cost.

## My calls (not yet confirmed by user)
- Java package `com.pms` and "PMS" wording are renamed in a separate later step, not in cleanup.
- Existing planning, reporting, shifts, downtime stay as is.
- `ProcessProfile` is versioned per item/step and effective-dated, approved via the existing approval engine.
- Slice 1 uses a baked snack with flour as the example.
- Source rules: the two user documents are authoritative for rule names, flags and formula shapes. They are not in the repo yet; step 1 saves them under `docs/domain/`. Numeric tables (AQL levels, thresholds, z-values) are **profile data**, not code; slice 1 ships example profiles marked as seed values.
- Baseline: repo is mid-rename (`pms-*` → `fms-*`). Plan from the current working tree. Step 1 first checks what else uses outbox/inbox and dispatch, and removes only what is unused or out of scope. Tests of removed features go with them.
- Data: kickoff calls this an imaginary platform, so no production data. Removal migrations are plain drops.
- Lots: many-to-many lineage (a lot can feed many batches, a batch can blend lots). Consumption is recorded per work-order step. Trace is a DAG.
- Cost: keep and extend existing actual costing. Cost impact in a `CalculationTrace` is money (existing cost rates) plus quantity. Loss cost events need no approval in slice 1.
- Profiles: version pinned at work-order start (step-level override needs an approval). In-flight batches keep their pinned version. Slice 1 approver is the existing admin role.
- Time: engine runs on the server only. Readings carry a device timestamp and a server receive time; rules use device time, and trace stores both. Offline mobile shows readings as "pending check" until sync.
- Scale: one plant, modest volume. Trace rows are append-only, indexed by batch and lot. No partitioning yet.
- Craft packaging: slice 1 buys only, but item model allows a lot to be both consumed and produced.
- Compliance: see the Compliance section below (decided by user 2026-12-17). QA release is a normal approval; no e-signature feature.

## Compliance (BPOM CPPOB and Halal SJPH) — factory level only
Decided by user: in scope, operational only. Out of scope: government portal filings, legal label approvals, administrative paperwork.
- **Halal gate at receiving:** each supplier/item carries a Halal certificate (number, issuer, expiry), for ingredients and food-contact packaging. GRN lot is blocked (`HALAL_CERT_MISSING`, `HALAL_CERT_EXPIRED`) until valid or approved override. Expiry also re-checks lots before issue to production. Flags are engine threshold rules over versioned profile data.
- **Halal line/zone segregation:** reuse the allergen changeover engine (graph/sequence pattern). Lines, zones and equipment get a status (`HALAL`, `NON_HALAL_HANDLED`); a transition from non-halal use to halal use requires a cleaning step (`HALAL_CHANGEOVER_BLOCK`, `WET_CLEAN_REQUIRED`). Non-halal ingredients cannot be bound to a halal-certified product or line.
- **BPOM metadata:** finished SKUs hold registration number (MD/ML etc.), and each FG lot holds batch code, production and expiry dates in the registered format. Missing metadata blocks QA release of the lot. We store and check; we do not file.
- **Audit dossiers:** a generated, read-only CPPOB/SJPH dossier per batch or FG lot, built from `CalculationTrace` rows and the lot genealogy graph: ingredient and packaging lots with Halal certs, process checks and flags, CIP records, changeovers, QC holds, release record. Exportable (PDF/CSV). Immutable once generated; regenerating makes a new version.
- **Slice placement:** Halal receiving gate and BPOM batch metadata join slice 1. Segregation and dossiers come as later slices (after allergen engine and trace graph exist).
- **Anti-goal:** becoming a document-filing or label-approval tool.

## Left to the builder
Table/column design, profile schema, flag storage, screens, test plan, exact file removal list.
