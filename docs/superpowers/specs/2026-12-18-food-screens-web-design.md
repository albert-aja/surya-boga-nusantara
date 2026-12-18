# Food Screens (Web First) — Design

Date: 2026-12-18. Status: draft for approval.

## Intent and why
The backend already runs the food rules: intake checks, Baker's %, step readings, process rule checks, packing checks, QA release, Halal gate, cold chain, FEFO, profiles, trace graph. The web and mobile apps have no screens for any of it, so nobody can use it without calling the API by hand. This work adds the web screens so one lot can walk the whole path on screen: receive → intake checks → make (readings, flags) → pack → QA release → cold store → trace. Every step shows its flags right after the user saves.

Source: the gap review in this session (2026-12-18), the food pivot design (`2026-12-17-food-factory-pivot-design.md`), and the rules in `docs/domain/`.

## Goals
- Each existing food API has a screen that uses it.
- A new **Lot page** brings together everything known about one lot: status, flags, checks, pack and release, cold chain, trace.
- Rule forms (profile params and rule inputs) are drawn from a rule catalog the backend serves, so a new rule needs no new screen.
- Flags read the same everywhere: code, severity, plain-language label, and whether the flag blocks.

## Non-goals
- Mobile (Flutter) screens. They come next, as their own design. Floor staff use the web station mode on a tablet until then.
- New rules (OEE, shrinkage, cold room telemetry, packaging made in-house), segregation, audit dossiers. These are later jobs in the agreed order.
- Changing what any rule computes.

## Anti-goals
- Hand-made forms per rule. Twenty forms that drift from the backend validator is the failure this design avoids.
- The web doing rule math or deciding pass/fail. The backend decides. The web only shows what it returns.
- Hiding a block reason. If QA release or issue is blocked, the screen says why.

## Constraints
- Web stack stays: React 19, MUI 9, React Query, react-hook-form + zod, react-router 7, one folder per feature under `fms-web/src/features/`, tests with vitest + Testing Library next to each page.
- Menu entries live in `fms-web/src/lib/navigation.ts` and are shown by permission. Routes live in `App.tsx` behind `ProtectedRoute`. The backend still enforces every permission.
- Existing permissions to reuse: `PROCESS_VIEW`, `PROCESS_CHECK`, `PACK_CHECK`, `QA_RELEASE`, `COLD_VIEW`, `COLD_RECORD`, `HALAL_VIEW`, `HALAL_MANAGE`, `HALAL_OVERRIDE`, `PROFILE_VIEW`, `PROFILE_MANAGE`, `TRACE_VIEW`, `ENGINE_RUN`, `QC_VIEW`, `QC_INSPECT`, `WO_VIEW`, `WO_EXECUTE`.
- Writes send an `Idempotency-Key` header (the existing `apiClient` pattern).
- Backend additions follow its rules: ArchUnit module boundaries, append-only Flyway migrations, ITs on Testcontainers.

## Approaches
- **A. Web first, all steps (picked by user, 2026-12-18).** QA and managers use the desk web app. The floor uses web station mode on a tablet. One codebase, quick to show end to end. Weak spot: no offline on the floor until mobile follows.
- B. Mobile first for floor readings, web for QA only. Closer to a real pilot (offline, scanner), but two codebases at once and slower to show the whole path.

Within A, two calls by Claude:
- **Rule forms from a backend catalog**, rather than hand-made forms. The param keys, ranges and optional keys already live in `ProfileParamValidator`. Serving them as data keeps one source of truth.
- **A Lot page as the hub**, rather than spreading lot facts across the inspection, packing and stock pages. QA thinks in lots, and the web has no lot detail page today (only the list at `GET /api/v1/stock/lots`).

## Screens

### Menu (new and changed entries)
```
Production   ▸ Work orders · Station mode            (existing, gain readings)
Quality      ▸ Inspections · Lots (new) · Lot holds (new) · Recalls
Compliance   ▸ Halal certificates (new) · Item compliance (new)
Cold chain   ▸ Room readings (new) · FEFO list (new)
Setup        ▸ Process profiles (new)
```

### Lot page — `/lots/:id` (new)
```
┌ LOT FG-0412 · Choco wafer 120g · Factory A          [QUARANTINED] ┐
│ Made 2026-12-18 · Expires 2027-03-18 · BPOM MD 123… · Halal ✓      │
│ Open flags: HIGH_RESIDUAL_OXYGEN ▲ block   SHELF_LIFE_LOW ●        │
│ Tabs: Checks | Pack & release | Cold chain | Trace | Holds         │
│ [QA release]  disabled — "MAP check failed (O₂ 1.8% > 1.0%)"       │
└────────────────────────────────────────────────────────────────────┘
```
- **Checks:** every rule run for this lot, newest first: rule, time (device and server), profile version, metrics, flags. Click opens the full calculation trace.
- **Pack & release:** net weight check (sample weights list, units in lot), MAP check (O₂, CO₂, seal test), the release checklist the backend returns, the QA release button with note. If it is blocked, the reasons from the backend are listed.
- **Cold chain:** shelf-life check of the lot in its warehouse (Q10), with remaining hours and flags.
- **Trace:** the lot graph, upstream to raw and packaging lots and downstream to FG lots and pallets. It shows as an indented tree in two directions, with a "truncated" note when the backend cuts the graph. Each node links to its Lot page.
- **Holds:** compliance and QC holds on the lot, with an override button (`HALAL_OVERRIDE`, reason required).
- The **Lots** list (`/lots`) uses the existing lot list API, filtered by item, status and expiry.

### Receive — inspection page (changed)
- New tab **Intake checks** on `/quality/inspections/:id`: an AQL form (sample size, defects) and a water activity form (a_w, moisture). Each shows the result card (metrics + flags) after save, and earlier checks below.
- A Halal hold banner on the receipt and inspection when the lot is held (`HALAL_CERT_MISSING`, `HALAL_CERT_EXPIRED`), linking to Lot holds.

### Make — work order and station (changed)
- **Batch plan** panel on `/work-orders/:id`: batch size in, Baker's % lines and flags (`HYDRATION_OUT_OF_SPEC`, `MIXER_OVER_CAPACITY`) out.
- **Step readings** panel on each operation: weight log (for the moisture curve), a "check moisture" action, and a **Run process check** form. The user picks a rule allowed for the step; the form is drawn from the catalog. Earlier checks for the step are listed.
- **Station mode** (`/station`) shows the same readings panel, large touch targets, one step at a time.

### Compliance (new)
- **Halal certificates:** list, filter by supplier or item and by expiry. Create, and revoke with a reason.
- **Item compliance:** per item, the Halal flag, BPOM registration number, and QA release rules (`GET/PUT /compliance/items/{id}` and `/release-rules`). This is also reachable as a tab on the item page.
- **Lot holds:** every lot on a compliance hold, with its reason and an override.

### Cold chain (new)
- **Room readings:** pick a warehouse, log a temperature with time, and see recent readings with flags.
- **FEFO list:** available lots per warehouse ranked by FEFO score, showing remaining shelf life and flags. Each row links to its Lot page.

### Process profiles (new)
- List by rule, item, factory and status (draft, submitted, active, retired).
- Create a draft: pick a rule, then a form drawn from the catalog's param list (number fields with ranges, optional fields, lists). Set effective dates. Submit for approval. Retire.
- Approval goes through the existing approvals inbox.

## Shared flag display
One component everywhere a rule result shows: the flag code, a plain label, a severity colour (info / warn / block), and a "blocks" marker when `blocking` is true. Labels live in one web file keyed by flag code. A code with no label shows the code itself, so a new backend flag never breaks the screen.

## Backend additions
1. **Rule catalog** — `GET /api/v1/process/rules` grows from a list of codes into a list of rule entries: code, name, pattern (time-series / threshold / graph), which subject types it applies to, **param fields** (key, type, required, min/max or positive, list), and **input fields** (key, type, required, repeating group for readings such as time + temp). The param part comes from what `ProfileParamValidator` holds today, moved into one catalog the validator also reads. The input part comes from each rule's input record. Keep the old code-only response available until the web no longer uses it, or change it in one step with the web.
2. **Lot detail** — `GET /api/v1/lots/{id}` (or under `/stock/lots/{id}`): lot header (item, factory, status, dates, BPOM batch metadata, Halal state), current open flags, holds, and stock by warehouse/bin. It is a read model that gathers what the inventory, compliance, packing and engine modules already store, behind their ports so ArchUnit stays green.
3. **Checks by subject** — if no endpoint yet lists all calculation traces for one lot, add a read for it (the trace reader exists).
4. **Lot holds list across factories** reuses `GET /compliance/lot-holds`. No change unless filtering is missing.
5. **QA release eligibility** — `GET /api/v1/packing/lots/{lotId}/qa-release/eligibility`. It is a read-only dry run of the same checks `QaReleaseService` and the release blockers (`BpomReleaseBlocker`, `PackCheckReleaseBlocker`) do. Unlike the release itself, which stops at the first failure, it collects **every** failing reason (code + message). The checks are shared code, so the dry run and the real release cannot disagree. The button is disabled while the list is non-empty. The release POST still re-checks.
6. **Latest cold assessment** — a read of the lot's most recent Q10 assessment per warehouse, built from calculation traces. The Cold chain tab shows it with a **Re-assess** action. That action needs `COLD_RECORD` and asks for a warehouse when the lot sits in more than one. Opening the tab never writes a trace.

## Decisions on reviewer questions (Claude's calls, 2026-12-18)
- **Open flags** = flags in the **latest run of each rule** for the lot's checks (one result per rule + subject). An older run is replaced by a newer run of the same rule. Compliance holds and the release eligibility list show beside them. Nothing is closed by hand.
- **Checks tab scope** = traces whose subject is the lot, plus those of its **own receipt inspection** and the **work order / batch that produced it** (one hop through lineage, not the whole graph). Each row shows which subject it came from.
- **Holds tab:** compliance holds can be overridden (existing endpoint, `HALAL_OVERRIDE`). QC holds (lot status HOLD/QUARANTINE, recall quarantine, open or failed inspection) show **read-only**, with a link to where they are resolved (inspection, NCR, recall). No new override.
## Step rules: allowed and required (decided by user, 2026-12-18)
- Each **routing operation** gets a list of step rules: rule code + **required** yes/no. The process engineer sets it on the routing version, and it is approved with that version, as routing changes are today. An append-only migration adds the table under `rtg`.
- Process checks gain a new subject type **`WO_OPERATION`** (work order + operation seq), so a check belongs to one step. The step readings panel lists only that step's allowed rules, and its earlier checks.
- **Completing a work order operation is blocked** while any required rule has no passing latest run for that step. "Passing" means its latest run has no blocking flag. The error names each missing or failing rule (`STEP_CHECK_REQUIRED`, `STEP_CHECK_FAILED`). The block holds in the web, station mode, and any later client, because the backend enforces it on operation complete.
- A run of a rule that is not on the step's allowed list is refused (`RULE_NOT_ALLOWED_FOR_STEP`).
- Routings with no step rules behave as today, so existing work orders and tests are unaffected.
- Screens: a **Step rules** section on each operation in the routing detail page (add rule, required toggle), and a checklist on the step readings panel (required ✓ / ✗ / not run).
- This backend work joins slice 4 (Make).

- **FEFO list:** the warehouse and the **item** are both required filters, matching `GET /cold-chain/fefo`. A ranking across all items is not in scope.

## Testing
- Each new or changed page gets a vitest test beside it, in the style of the existing ones: renders with mocked API, shows flags, shows the block reason, hides actions without permission.
- The catalog-drawn form gets its own tests: number ranges, optional fields, repeating reading rows, and that a server validation error shows on the right field.
- Backend: an IT for the catalog (every rule the runner knows has a catalog entry; the validator and catalog agree) and an IT for lot detail.
- One end-to-end walk as an acceptance check: seed a flour lot and a wafer SKU from the seed profiles. Then receive the flour, run intake checks, plan the batch, log readings, pack, fail then pass MAP, QA release, log a cold reading, see the lot on the FEFO list, and trace it back to flour. It is done by hand in the browser at first. Automating it is left to the builder.

## Build order (slices)
1. Shared flag display + rule catalog API + catalog-drawn form.
2. Lot page (header, checks, holds, trace) + lot detail API + Lots list.
3. Receive: intake checks tab and Halal banner.
4. Make: batch plan, step readings, process check, station mode.
5. Pack & release tab.
6. Cold chain: room readings, FEFO list, lot shelf-life tab.
7. Compliance pages and process profiles.

Each slice ships green (web tests, backend tests, ArchUnit) and is usable alone.

## Left to the builder
Component and file names, exact DTO shapes for the catalog and lot detail, whether lot detail lives in `inventory` or a new read module, the plain-language flag labels (English first; i18n stays as the app does it today), graph layout details, and paging and filter defaults.
