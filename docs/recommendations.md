# Recommendations

Ideas for the Surya Boga Nusantara food factory system, from working through the backend (phases 1–7 plus the first full Docker test run). Big and small, features and UI/UX. Nothing here is committed to; it is a menu.

Each item has a rough size: **S** (hours–1 day), **M** (a few days), **L** (a week or more). Items marked ⚠ fix a known gap in what is already built rather than add something new.

---

## 1. Fix first: known gaps in what exists ⚠

**Status 2026-12-23:** 1.1–1.13 are addressed on branch `fix-known-gaps` (not merged). The table below describes the gaps as they were.

These are real holes I know about. For a food factory, the first three are food-safety issues, not polish.

| # | Item | Why it matters | Size |
|---|------|----------------|------|
| 1.1 | **QA release must see NCR holds.** Today a lot with an open non-conformance can still be released. | A held lot shipping is the exact failure the system exists to prevent. | S |
| 1.2 | **Reservations allocate by plain expiry, not FEFO-with-rules.** Should respect quarantine, Halal status, allergen segregation, and remaining shelf-life minimums per customer/product. | Wrong lot picked = recall risk or short-dated product. | M |
| 1.3 | **Recall lineage is per work order (over-inclusive).** Trace by actual consumed lot → output lot, not by "everything in that work order". | Over-inclusive recalls cost money; under-inclusive ones cost trust. Make precision visible: show "confirmed" vs "possible" links. | M |
| 1.4 | **Trace graph has no pallet layer.** Add pallet/SSCC nodes between output lot and shipment-ready units. | Recall by pallet label is how a warehouse actually works. | M |
| 1.5 | **QA release is single-actor.** Add a second-person sign-off (four-eyes) for BLOCK-severity flags and for override of any rule failure. | Auditors (BPOM/SJPH) expect separation of duty. | S |
| 1.6 | **Repeat output into an existing lot re-quarantines with no audit entry.** | Silent state changes break traceability. | S |
| 1.7 | **Lot metadata/status is global across factories.** Decide: per-factory or truly shared, then enforce. | Multi-factory data leakage is a bug waiting for factory #2. | M |
| 1.8 | **BPOM check lacks production date.** Registration validity should be checked against the production date, not "today". | A SKU can be valid today and was not valid when produced (or vice versa). | S |
| 1.9 | **`itemId` on a process rule check is client-chosen and unverified.** Verify it belongs to the subject. | Prevents attaching a passing check to the wrong product. | S |
| 1.10 | **Rounding before comparison** in rapid-cooling minutes and fermentation rate. | Borderline pass/fail should use the exact value (as PU/freezing already do). | S |
| 1.11 | **Rename `com.pms` → `com.sbn` (or similar).** Do it early, in one mechanical commit, before more code piles up. | Every phase makes this more expensive. | S–M |
| 1.12 | **Re-enable or delete `RlsSpikeIT`.** Decide whether row-level security is a goal. If yes, spike it against the real schema. | A disabled test is a decision nobody made. | S |
| 1.13 | **Run `./mvnw test` (with Docker) in CI** on every PR. The first Docker run found real bugs in code that had never executed. | Never again ship "tests pass" when half the tests did not run. | S |

---

## 2. Compliance features still in the spec

| # | Feature | Notes | Size |
|---|---------|-------|------|
| 2.1 | **Halal line/zone segregation** | Reuse the allergen changeover engine: a line/zone has a Halal status; switching from non-Halal to Halal requires a verified wash/changeover step with a recorded sign-off. Block work-order start if not cleared. | M |
| 2.2 | **CPPOB / SJPH audit dossier generator** | One button: pick a product + date range → a single PDF/ZIP with receiving records, Halal certs at time of use, process rule traces, CCP records, lot genealogy, deviations and their closure. Built from `CalculationTrace` + genealogy, no new data entry. | L |
| 2.3 | **Certificate expiry cockpit** | One screen: every Halal cert, BPOM registration, supplier audit, calibration cert, pest-control contract, ordered by days to expiry, with 90/60/30-day reminders. | S–M |
| 2.4 | **Mock recall drill** | A "run a drill" mode: pick a lot, run the forward/backward trace, time it, store the result as evidence. BPOM and most customers ask for drill evidence annually. Target metric: trace to 100% of affected customers in under 2–4 hours. | M |
| 2.5 | **Deviation / CAPA workflow** | NCR → root cause → corrective action → verification → close, with due dates and escalation. Link to the lot, rule check, or audit finding that triggered it. | M |
| 2.6 | **HACCP plan model** | Hazard analysis table → CCPs → critical limits → monitoring → corrective action. Connect CCPs to the existing process rules (PU/F0, cooling, freezing, frying oil) so a rule's BLOCK flag *is* the CCP deviation. | L |
| 2.7 | **Allergen matrix & label cross-check** | Matrix of product × allergen auto-derived from BOM; warn if a recipe change introduces an allergen not on the SKU's declared list (operational check, not legal label approval). | M |
| 2.8 | **Supplier approval & scorecard** | Approved supplier list, doc expiry, incoming QC reject rate, on-time rate, cert status. Block PO to an unapproved/expired supplier. | M |
| 2.9 | **Calibration register** | Thermometers, scales, pH meters, probes: due dates, certificates, and "out of calibration → readings since last good check are flagged" (this feeds directly into trace credibility). | M |
| 2.10 | **Sanitation / GMP checklists** | Pre-op inspection, daily line clearance, pest-control log, personnel hygiene. Mobile-first, photo attach, sign-off. | M |
| 2.11 | **Foreign-body / metal detector log** | Detector test (with test pieces) at start, hourly, end; reject counts per lot; auto-hold on a failed check. | S–M |
| 2.12 | **Environmental monitoring** | Swab sites, results, trends, escalation (relevant for ready-to-eat / chilled lines). | M |

---

## 3. Production & operations features

| # | Feature | Notes | Size |
|---|---------|-------|------|
| 3.1 | **Yield & loss tracking per step** | Theoretical vs actual yield at each stage (thaw, trim, cook, cool, pack). Show where the loss is, in kg and Rupiah. This is usually where food plants find the biggest money. | M |
| 3.2 | **OEE per line** | Availability × performance × quality, with downtime reason codes captured by the operator (changeover, jam, no material, QC hold, cleaning). | L |
| 3.3 | **Changeover time optimizer / sequence suggestion** | Suggest the order of work orders that minimizes allergen/Halal changeovers (light → dark, no-allergen → allergen). The data is already in the changeover engine. | M |
| 3.4 | **Packaging crafting** | Packaging BOM (film, tray, carton, label), usage vs standard, label reconciliation (printed vs used vs destroyed). Label mix-ups are a top recall cause. | M |
| 3.5 | **Cold-chain extras** | Door-open alarms, defrost-cycle awareness (don't alarm during defrost), excursion duration + lot-impact assessment, data-logger import. | M |
| 3.6 | **Shelf-life management** | Per-SKU shelf-life, remaining-life at receipt/shipment, "use first" suggestions, near-expiry list with suggested actions (rework, discount to internal use, destroy). | M |
| 3.7 | **Rework handling** | Controlled rework: which lot goes back into which formula, max % allowed, allergen compatibility, new lot gets the rework parent in its genealogy. | M |
| 3.8 | **Scale / device integration** | Read weights straight from a bench scale or checkweigher (USB/serial/MQTT) rather than typing. Removes the biggest source of data-entry error. | M–L |
| 3.9 | **Label printing** | ZPL templates for lot, pallet (SSCC), and ingredient labels, with a reprint audit trail. | M |
| 3.10 | **Maintenance (light CMMS)** | Preventive maintenance schedules per equipment; link breakdowns to OEE downtime; spare parts. Keep it small; link to Frying/Pasteurizer/CIP equipment already in the engine. | L |
| 3.11 | **Production planning with material check** | When planning a work order, show "can I make it": ingredient availability by FEFO, packaging, equipment/line free, Halal-zone free. Warn before release, not at the line. | M |
| 3.12 | **Operational cost: energy, water, steam per batch** | Meter readings per line/batch → cost per kg. Factory operational cost only, as scoped. | M |
| 3.13 | **Operator & shift handover** | Shift log: what's running, what's on hold, open issues; read-and-acknowledge by the next shift. | S–M |

---

## 4. Analytics & dashboards

| # | Item | Notes | Size |
|---|------|-------|------|
| 4.1 | **Plant manager home** | Today: running WOs, lots on hold, open NCRs, expiring certs, cold-chain alarms, yield vs target. One screen, no clicking. | M |
| 4.2 | **QA dashboard** | Pending releases, rule-check BLOCK/WARN rate by rule and line, top deviation causes, first-pass-yield. | M |
| 4.3 | **Rule-check trend charts** | Plot frying oil TPM/FFA over time per fryer, brine concentration drift, fermentation curves. Predict "oil change due in ~N hours". The engine already stores every reading. | M |
| 4.4 | **Statistical process control (SPC)** | Control charts (X-bar/R) for fill weight, pH, Brix, with Western Electric rules. Trigger a flag before the hard limit is reached. | M |
| 4.5 | **Cost per kg waterfall** | Material → labor → overhead → loss, per product and per month, with variance to standard (cost phase data already exists). | M |
| 4.6 | **Scheduled reports by email/WhatsApp** | Daily production summary, weekly QA summary, certificate-expiry digest. Indonesian factories live on WhatsApp; a bot or link there beats another login. | M |
| 4.7 | **CSV/Excel export everywhere** | Every table gets "Export". Cheap and heavily used. | S |

---

## 5. Web UI / UX

The web app already has many screens (lots, traceability, quality, planning, costing). Check each item below against what exists before building it.

**Principles**
- **Two audiences, two designs.** Office users (planners, QA, finance) use dense tables and keyboard. Floor users (operators, warehouse, QC) use big touch targets and almost no typing. Don't force one layout on both.
- **Bahasa Indonesia first, English second.** Full i18n from day one (labels, units, dates, error messages, rule explanations). Keys, not hard-coded strings.
- **Status is a colour *and* a word *and* an icon.** Never colour alone (colour-blind users, black-and-white prints, bright factory light).
- **Every number shows its unit and its source.** Click a number → see the CalculationTrace behind it.

**Concrete items**

| # | Item | Size |
|---|------|------|
| 5.1 | **Global search (Ctrl/Cmd+K)**: type a lot number, SSCC, WO number, SKU, supplier → jump straight there. The most-used feature in any traceability tool. | M |
| 5.2 | **Lot page as the hub**: one lot → genealogy (up/down), QC results, rule checks, location, holds, certs in force at time of use, timeline. Everything else links *to* the lot page. | M |
| 5.3 | **Interactive genealogy graph**: expandable tree/graph, forward/backward toggle, highlight "on hold"/"recalled", export to PDF for auditors. | M |
| 5.4 | **"Why was this blocked?" explanations**: every BLOCK/WARN flag shows the rule, the measured value, the limit, the profile version, and what to do next, in plain Indonesian. Turn the trace into guidance. | S–M |
| 5.5 | **Profile editor with live validation + diff**: edit a ProcessProfile, see validation (using `ProfileParamValidator` server-side), see a diff against the active version, require a reason and approver before activating. | M |
| 5.6 | **Rule test bench ("what if")**: paste/enter readings, run a rule against a profile without saving, see metrics + flags + steps. Great for training and for QA to validate a new profile. | S–M |
| 5.7 | **Inline reading entry with instant feedback**: as an operator types a temperature, show pass/warn/block immediately (call the rule, don't wait for submit). | M |
| 5.8 | **Empty states that teach**: "No lots on hold. Holds appear here when QA places one." with a button to the relevant action. | S |
| 5.9 | **Saved filters & column pickers** on every list; remember per user. | S–M |
| 5.10 | **Audit trail panel on every record** ("History" tab): who, what, when, old → new. The data exists; surface it. | M |
| 5.11 | **Print/PDF-friendly views** for batch record, CoA, and trace report with factory header and signature blocks. | M |
| 5.12 | **Dark mode / high-contrast mode** (office dark mode; floor high-contrast). | S |
| 5.13 | **Keyboard shortcuts & bulk actions** for power users (QA releasing 30 lots should not be 30 modal dialogs). | S–M |
| 5.14 | **Confirm only where it hurts**: destructive/irreversible actions (release, scrap, recall) need a typed or two-step confirm with consequence text; everything else should be undoable instead of confirmed. | S |
| 5.15 | **Accessible by default**: focus order, labels, contrast ≥ 4.5:1, no hover-only info. | S (ongoing) |

---

## 6. Mobile / floor UX (Flutter)

| # | Item | Size |
|---|------|------|
| 6.1 | **Barcode/QR/SSCC scan as the primary input.** Scan lot → scan bin → confirm. Typing is the fallback. Use the camera first, Bluetooth/Zebra scanner support second. | M |
| 6.2 | **Glove-friendly UI**: ≥ 56 px targets, big primary action at the bottom within thumb reach, no tiny dropdowns, number pad for quantities. | S (design rule) |
| 6.3 | **Offline-first for the warehouse and cold room** (Wi-Fi is poor in freezers): queue actions with the idempotency keys already in the API, sync when back online, show a clear "N pending" badge. | L |
| 6.4 | **Guided receiving flow**: PO → scan → temperature at arrival → Halal cert check → COA photo → accept/reject/quarantine in under 60 s per pallet. | M |
| 6.5 | **Guided CCP check cards**: one card per check with the limit shown large, big numeric entry, instant pass/fail, mandatory corrective action on fail. | M |
| 6.6 | **Photo evidence** attached to checks, receiving, and NCRs (compressed, timestamped, tied to the record). | S–M |
| 6.7 | **Voice/tap shortcuts for downtime reasons**: 6 big buttons (jam, no material, changeover, cleaning, QC hold, other). | S |
| 6.8 | **Push notifications for holds and excursions** to the people who need to act (QA lead, shift supervisor), with acknowledge. | M |
| 6.9 | **Tablet "line display" mode**: wall-mounted screen showing current WO, target vs actual, next step, any active hold. Large type, auto-refresh. | M |
| 6.10 | **Language toggle on the device**, defaulting to Indonesian; simple vocabulary, icons for the low-literacy case. | S |

---

## 7. Platform, security, and engineering

| # | Item | Notes | Size |
|---|------|-------|------|
| 7.1 | **Electronic signatures** with meaning ("reviewed", "approved", "released"), re-auth at signing, tamper-evident. Needed for batch records that stand up in an audit. | M |
| 7.2 | **Data retention policy** per record type (batch records often 1–2 years beyond shelf life); archival rather than delete. | S–M |
| 7.3 | **Role design review**: a permission matrix (operator / supervisor / QA / QA manager / planner / auditor read-only / admin) and a test that fails when a new endpoint lacks a permission. Process permission exists already; make it systemic. | M |
| 7.4 | **Auditor read-only role + time-boxed access link** for BPOM/Halal auditors. | S–M |
| 7.5 | **Observability**: structured logs with factory/user/request IDs, metrics (request rate/latency, rule-check pass/fail), basic alerts. | M |
| 7.6 | **Backups + restore drill.** A backup that has never been restored is a hope. Script it, schedule it, test it quarterly. | S–M |
| 7.7 | **Migration safety**: CI job that applies V1→latest on a fresh Postgres and on a copy of production schema. (First Docker run proved all 46 apply; keep it proven.) | S |
| 7.8 | **API contract + generated clients**: OpenAPI as source of truth, generate TypeScript for web and Dart for mobile to stop shape drift. | M |
| 7.9 | **Seed/demo dataset** that tells a story (one product, one supplier, a recall drill) for demos, training, and screenshot tests. | S–M |
| 7.10 | **Test pyramid housekeeping**: keep non-Docker suite fast (< 1 min), mark IT tests, parallelize Testcontainers with a shared container, and add a few end-to-end "golden path" tests (receive → produce → QC → release → trace). | M |
| 7.11 | **Feature flags UI** (flags already drive rules): who changed what, per factory, with audit. | S–M |
| 7.12 | **Time and timezone discipline**: store UTC, display Asia/Jakarta (WIB) or the factory's zone; shift boundaries per factory. | S |

---

## 8. Integrations (later)

| # | Item | Size |
|---|------|------|
| 8.1 | ERP / accounting export (SAP, Accurate, Jurnal): cost and inventory postings, one-way first. | L |
| 8.2 | Supplier portal (view POs, upload COA/Halal cert, confirm delivery). | L |
| 8.3 | Data-logger / IoT ingest (cold rooms, retorts, fryers) via MQTT or CSV drop; rules run automatically on arrival. | L |
| 8.4 | Customer-facing trace report (PDF with QR) for key accounts. Factory side only; no e-commerce. | M |
| 8.5 | SSO with company identity provider. | M |

---

## 9. Suggested order

1. **Safety and trust (1–2 weeks):** 1.1, 1.5, 1.6, 1.8, 1.9, 1.13, then 1.11 (rename).
2. **Make recalls precise (2–3 weeks):** 1.2, 1.3, 1.4, 2.4 (mock recall drill as the proof).
3. **Finish compliance scope (3–4 weeks):** 2.1 Halal segregation, 2.2 dossiers, 2.3 expiry cockpit.
4. **First usable screens (4–6 weeks):** global search (5.1), lot page (5.2), "why blocked" (5.4), receiving flow on mobile (6.4) and CCP cards (6.5).
5. **Money and efficiency:** 3.1 yield/loss, 3.2 OEE, 4.1 plant manager home.
6. **Then** offline mobile, device integration, HACCP model, integrations.

The principle behind the order: first make what exists *correct*, then make recalls *fast and precise*, then make the data *easy to enter and easy to read*. A food-safety system earns trust by being right under audit, not by having the most screens.
