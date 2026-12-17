# Food Pivot Intake Implementation Plan (Halal gate + intake checks)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** When a goods receipt is posted, hold any lot whose item needs a valid Halal certificate that the supplier does not have, run AQL and water-activity checks through the engine with a recorded `CalculationTrace`, and let profiles be activated only through the approval engine.

**Architecture:** A new `compliance` module (schema `compliance`) owns Halal certificates and lot holds. It plugs into procurement and inventory only through small interfaces in `com.pms.platform.compliance` (same pattern as `IncomingQcGate`), because nothing may depend on procurement. QC gets engine-backed checks on incoming inspections. The engine gains `resolveActive` for profile lookup and approval-routed activation.

**Tech Stack:** Java 21, Spring Boot, Postgres 16 + Flyway, JUnit 5, ArchUnit-style source tests, Testcontainers (`*IT` need Docker; if Docker is off, they are compile-only and must be reported as not run).

**Spec:** `docs/superpowers/specs/2026-12-17-food-factory-pivot-design.md` (sections Compliance, Engine design, Slice 1). **Previous plan:** `docs/superpowers/plans/2026-12-17-food-pivot-foundation.md` (built). Source rules: `docs/domain/`.

**Plan series:** plan 2 of N. Later plans: formulation + baking (Baker's %, moisture curve); packing + BPOM metadata (net weight, MAP, retail/bulk); cold-chain FEFO + trace graph; Halal line segregation + dossiers; web and mobile screens for all of it. This plan is backend only.

## Global Constraints

- Migrations append-only: new files start at `V35__…sql` and run in order V35, V36, V37, V38.
- Rules (`com.pms.engine.core`, `com.pms.engine.rules`) stay pure: no Spring, JPA/JDBC, or other module imports (`EngineBoundaryTest`).
- Thresholds and day counts live in `ProcessProfile` params, never constants in rule code.
- Every engine run writes a `CalculationTrace` through `RuleRunner.run(Rule<I>, UUID profileId, I input, Instant deviceTime, TraceContext ctx)`; `TraceContext(UUID factoryId, String subjectType, UUID subjectId, BigDecimal costImpact, String costCurrency)`.
- Existing module rules: nothing outside `com.pms.procurement` may depend on it; repositories only through classes named `*Service`; table-ownership source tests scan all of `src/main/java/com/pms` (update the owner's regex when adding tables).
- Halal scope is operational only: no portal filing, no label approval. Applies to ingredients and food-contact packaging (flagged per item).
- Flag names: `HALAL_CERT_MISSING`, `HALAL_CERT_EXPIRED`, `SAFE_DRY_STORAGE`, `MOLD_RISK_HIGH`, `REQUIRES_REDRYING`, plus existing AQL flags (`LOT_ACCEPTED`, `CONDITIONAL_USE_REWORK`, `LOT_REJECTED_RETURN`).
- Tests that need Docker are written and must compile; say plainly in the ledger that they were not run if Docker is off.

## Review Focus

- A lot with no `lot_no` on the receipt line gets no lot, so no hold is possible (expect: receipt still posts; the gate decision is recorded on the line as "no lot, not held"; add a log-level note, no crash).
- Cert valid on the receipt date but expiring before the lot is used: gate passes on receipt date; a later re-check before issue is out of scope here (expect: documented, not silently assumed).
- QC inspection marked PASSED on a lot that also has an open Halal hold (expect: lot stays held; QC completion does not fail the whole transaction silently, it returns a clear 422).
- Same override requested twice, or by a user without `HALAL_OVERRIDE` (expect: idempotent no-op / 403).
- Water activity exactly on a band edge (0.60, 0.85) and a missing moisture reading (expect: defined band per task 1 tests, no NPE).
- Two ACTIVE profiles for one rule/factory (expect: item-specific wins over factory-wide; among equals, highest version wins; tie impossible by unique index).

---

## File Structure

- Create (engine): `engine/rules/HalalCertRule.java`, `HalalCertInput.java`, `CertWindow.java`, `WaterActivityRule.java`, `WaterActivityInput.java` under `fms-backend/src/main/java/com/pms/`.
- Modify (engine): `engine/profile/ProcessProfileService.java`, `ProcessProfileRepository.java`, `JdbcProcessProfileRepository.java`; create `engine/profile/ProfileController.java`, `ProfileDtos.java`, `ProfileApprovalHandler.java`.
- Create (platform seams): `platform/compliance/ReceivingComplianceGate.java`, `ComplianceDecision.java`, `LotReleaseBlocker.java`.
- Create (module): `compliance/` package: `HalalCertificateService.java`, `ComplianceController.java`, `ComplianceDtos.java`, `ReceivingComplianceGateService.java`, `LotHoldService.java`, repositories.
- Modify: `procurement/GoodsReceiptService.java`, `inventory/LotStatusService.java`, `qc/InspectionService.java`; create `qc/IntakeCheckService.java`, `qc/IntakeCheckController.java`.
- Migrations: `V35__compliance_halal.sql`, `V36__grn_compliance_columns.sql`, `V37__qc_inspection_checks.sql`, `V38__profile_approval_and_permissions.sql`.
- Tests: next to each class; architecture tests under `src/test/java/com/pms/architecture`.

---

### Task 1: Halal certificate rule and water-activity rule (pure)

**Files:**
- Create: `engine/rules/CertWindow.java`, `HalalCertInput.java`, `HalalCertRule.java`, `WaterActivityInput.java`, `WaterActivityRule.java`
- Test: `src/test/java/com/pms/engine/rules/HalalCertRuleTest.java`, `WaterActivityRuleTest.java`

**Interfaces:**
- Consumes: `Rule<I>`, `RuleResult`, `Flag`, `Severity`, `RuleParams` from `com.pms.engine.core`.
- Produces:
  - `record CertWindow(LocalDate validFrom, LocalDate validTo)`; `record HalalCertInput(LocalDate onDate, List<CertWindow> certs)`; `HalalCertRule implements Rule<HalalCertInput>`, `code() == "HALAL_CERT_GATE"`. Params: `expiringSoonDays` (number). Flags: `HALAL_CERT_MISSING` (BLOCK, no certs at all), `HALAL_CERT_EXPIRED` (BLOCK, certs exist but none covers `onDate`), `HALAL_CERT_VALID` (INFO), `HALAL_CERT_EXPIRING_SOON` (WARN, valid but `validTo - onDate <= expiringSoonDays`, raised together with VALID). Metric: `daysToExpiry` (of the best covering cert, when valid).
  - `record WaterActivityInput(BigDecimal aw, BigDecimal moisturePct)` (`moisturePct` may be null); `WaterActivityRule implements Rule<WaterActivityInput>`, `code() == "WATER_ACTIVITY"`. Params: `shelfStableBelow` (0.60), `moldRiskMax` (0.85), `moistureMaxPct` (optional). Bands: `aw < shelfStableBelow` → `SAFE_DRY_STORAGE` (INFO); `shelfStableBelow <= aw <= moldRiskMax` → `MOLD_RISK_HIGH` (WARN); `aw > moldRiskMax` → `REQUIRES_REDRYING` (BLOCK). If `moisturePct` is given and `moistureMaxPct` param exists and moisture exceeds it → also `REQUIRES_REDRYING`. Metric: `aw`.

- [ ] **Step 1: Write failing tests.** `HalalCertRuleTest`: no certs → `HALAL_CERT_MISSING`; one cert 2026-01-01..2026-06-30 on 2026-12-17 → `HALAL_CERT_EXPIRED`; cert 2026-01-01..2027-12-31 → `HALAL_CERT_VALID` only, `daysToExpiry` 379; same cert ending 2027-01-10 with `expiringSoonDays` 30 → `HALAL_CERT_VALID` and `HALAL_CERT_EXPIRING_SOON`; cert starting 2026-12-18 on 2026-12-17 → `HALAL_CERT_EXPIRED` (not yet valid); `validTo` equal to `onDate` is valid; two certs, one expired one valid → valid; null `onDate` or null list → `IllegalArgumentException`; `validTo` before `validFrom` → `IllegalArgumentException`. `WaterActivityRuleTest`: aw 0.59 → `SAFE_DRY_STORAGE`; 0.60 → `MOLD_RISK_HIGH`; 0.85 → `MOLD_RISK_HIGH`; 0.86 → `REQUIRES_REDRYING`; aw 0.50 with moisture 14 and `moistureMaxPct` 12 → `SAFE_DRY_STORAGE` and `REQUIRES_REDRYING`; null `aw`, aw < 0 or aw > 1 → `IllegalArgumentException`; `shelfStableBelow > moldRiskMax` → `IllegalArgumentException`; missing param → message names the param.
- [ ] **Step 2: Run** `./mvnw test -Dtest=HalalCertRuleTest,WaterActivityRuleTest` in `fms-backend` → FAIL (classes missing).
- [ ] **Step 3: Implement** the records and rules with the signatures above; steps list shows the band compared. Use `BigDecimal` compare, no doubles for `aw`.
- [ ] **Step 4: Run** the same command plus `EngineBoundaryTest` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "Halal certificate and water activity rules"`.

### Task 2: Profile resolution (`resolveActive`)

**Files:**
- Modify: `engine/profile/ProcessProfileRepository.java`, `JdbcProcessProfileRepository.java`, `ProcessProfileService.java`
- Test: `src/test/java/com/pms/engine/profile/ProfileResolutionUnitTest.java` (extend the in-memory repo used by `ProcessProfileServiceUnitTest`)

**Interfaces:**
- Consumes: Plan-1 `ProcessProfile`, `ProfileStatus`, `ProcessProfileRepository`.
- Produces: `ProcessProfileRepository.findActive(UUID factoryId, String ruleCode, UUID itemId, LocalDate onDate): List<ProcessProfile>` (ACTIVE, `effectiveFrom <= onDate`, item match = given item OR null item); `ProcessProfileService.resolveActive(UUID factoryId, String ruleCode, UUID itemId, LocalDate onDate): Optional<ProcessProfile>` and `getFor(UUID factoryId, String ruleCode, UUID itemId, LocalDate onDate): ProcessProfile` (throws `IllegalStateException("No active profile for rule X")` when none). Order: item-specific beats factory-wide; then higher `effectiveFrom`; then higher `version`.

- [ ] **Step 1: Write failing tests**: item-specific beats factory-wide; among two factory-wide actives the later `effectiveFrom` wins, same date → higher version; DRAFT, RETIRED and future-dated are ignored; none → `resolveActive` empty and `getFor` throws; another factory's profile is never returned.
- [ ] **Step 2: Run** `./mvnw test -Dtest=ProfileResolutionUnitTest` → FAIL.
- [ ] **Step 3: Implement** `findActive` (SQL: `status='ACTIVE' and effective_from <= ? and (item_id = ? or item_id is null)`) and the ordering in the service (pure Java, not SQL).
- [ ] **Step 4: Run** → PASS; run full non-Docker suite `./mvnw test "-Dtest=!*IT,!SsccTest"` → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "resolve active process profile"`.

### Task 3: Profile API with approval-routed activation

**Files:**
- Create: `engine/profile/ProfileController.java`, `ProfileDtos.java`, `ProfileApprovalHandler.java`, `db/migration/V38__profile_approval_and_permissions.sql`
- Modify: `ProcessProfileService.java` (add `submitForActivation`, `completeActivation`, `completeRejection`)
- Test: `src/test/java/com/pms/engine/profile/ProfileApprovalHandlerUnitTest.java`, `src/test/java/com/pms/engine/profile/ProfileApiIT.java`

**Interfaces:**
- Consumes: `ApprovalService.submit(ApprovalSubmitCommand)` and `ApprovalOutcomeHandler` (see `com.pms.bom.BomApprovalHandler` and `V29__approval_foundation.sql` for the pattern and policy table columns); `ScopeGuard`; `IdempotencyService`.
- Produces: endpoints `POST /api/v1/engine/profiles` (create DRAFT, needs `PROFILE_MANAGE` org-wide), `GET /api/v1/engine/profiles?factoryId=&ruleCode=`, `POST /api/v1/engine/profiles/{id}/submit` (needs `PROFILE_MANAGE`, creates an approval with docType `PROCESS_PROFILE`), `POST /api/v1/engine/profiles/{id}/retire`. `ProfileApprovalHandler implements ApprovalOutcomeHandler` (`supports("PROCESS_PROFILE")`): on approved → service sets ACTIVE; on rejected/cancelled → stays DRAFT. New permissions `PROFILE_APPROVE` (approver) and `PROFILE_VIEW`; policy row `PROCESS_PROFILE` single step, approver permission `PROFILE_APPROVE`, `allow_same_approver false`. `ProcessProfileService.activate` becomes package-private and is no longer reachable from outside the engine package except through the handler (closes the plan-1 gap).

- [ ] **Step 1: Write failing tests**: `ProfileApprovalHandlerUnitTest` — `onApproved` activates a DRAFT profile; `onApproved` on an already ACTIVE profile is a no-op (idempotent); `onRejected` leaves DRAFT; `supports` true only for `PROCESS_PROFILE`. `ProfileApiIT` (Docker) — create → submit → approve through `/api/v1/approvals/{id}/approve` → profile ACTIVE; user without `PROFILE_MANAGE` gets 403; submitter cannot approve own profile (maker-checker).
- [ ] **Step 2: Run** the unit test → FAIL.
- [ ] **Step 3: Implement** controller, DTOs, handler. Migration `V38`: copy the insert shape from `V29` for `approval.policy` and `approval.policy_step`; add `iam.permission` rows `PROFILE_APPROVE`, `PROFILE_VIEW`; grant `PROFILE_MANAGE`/`PROFILE_APPROVE`/`PROFILE_VIEW` to `SUPER_ADMIN`, `PROFILE_VIEW` to `FACTORY_MANAGER` and `VIEWER`. If `approval.policy.doc_type` has a check constraint, extend it in the same migration.
- [ ] **Step 4: Run** unit tests + `./mvnw test "-Dtest=!*IT,!SsccTest"` → PASS. Compile the IT.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "approval-routed profile activation"`.

### Task 4: Compliance module data: certificates and item flags

**Files:**
- Create: `db/migration/V35__compliance_halal.sql`, `compliance/HalalCertificate.java`, `ItemCompliance.java`, `ComplianceRepositories.java`, `HalalCertificateService.java`, `ComplianceController.java`, `ComplianceDtos.java`
- Test: `src/test/java/com/pms/compliance/HalalCertificateServiceUnitTest.java`, `src/test/java/com/pms/architecture/ComplianceOwnershipTest.java`, `src/test/java/com/pms/compliance/ComplianceApiIT.java`

**Interfaces:**
- Consumes: `ScopeGuard`, `AuditService.record(action, type, id, factoryId, before, after)`, `IdempotencyService`; entity style of `com.pms.cost.CostRate` and `BaseEntity`.
- Produces: tables `compliance.halal_certificate(id, audit cols, supplier_id uuid not null, item_id uuid null, cert_no varchar(60) not null, issuer varchar(120) not null, valid_from date not null, valid_to date not null check (valid_to >= valid_from), status varchar(10) check in ('ACTIVE','REVOKED'))` with unique `(supplier_id, cert_no)`; `compliance.item_compliance(item_id uuid primary key, halal_required boolean not null default false, updated audit cols)`; permissions `HALAL_VIEW`, `HALAL_MANAGE`, `HALAL_OVERRIDE` (V35). Endpoints: `GET/POST /api/v1/compliance/halal-certificates`, `POST /{id}/revoke`, `PUT /api/v1/compliance/items/{itemId}` (body `{halalRequired}`), `GET /api/v1/compliance/items/{itemId}`. Service method `List<CertWindow>`-source: `HalalCertificateService.activeCertWindows(UUID supplierId, UUID itemId): List<CertWindow>` (certs of that supplier with `item_id = itemId` or `item_id is null`, status ACTIVE).
- Note: `supplier_id` and `item_id` have no database foreign key (module ownership); the service checks the supplier through the platform and the item through `ItemQuery.find(UUID)`; supplier existence is checked in Task 5's flow, here only `ItemQuery`.

- [ ] **Step 1: Write failing tests**: `HalalCertificateServiceUnitTest` — create rejects `validTo < validFrom` and blank `certNo` (400-style `BusinessRuleException`); duplicate `(supplierId, certNo)` → conflict; revoke makes `activeCertWindows` exclude the cert; `activeCertWindows` includes supplier-wide (null item) and item-specific certs only. `ComplianceOwnershipTest` — only `com.pms.compliance` mentions `compliance.(halal_certificate|item_compliance|lot_hold)`. `ComplianceApiIT` (Docker): 403 without `HALAL_MANAGE`; create then list.
- [ ] **Step 2: Run** `./mvnw test -Dtest=HalalCertificateServiceUnitTest,ComplianceOwnershipTest` → FAIL.
- [ ] **Step 3: Implement** migration, entities, repositories (used only by `*Service` classes), service, controller. Grant `HALAL_VIEW` to `SUPER_ADMIN`, `FACTORY_MANAGER`, `VIEWER`; `HALAL_MANAGE` and `HALAL_OVERRIDE` to `SUPER_ADMIN` and `FACTORY_MANAGER`.
- [ ] **Step 4: Run** unit tests + full non-Docker suite → PASS.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "compliance module: Halal certificates and item flags"`.

### Task 5: Receiving gate seam and lot hold

**Files:**
- Create: `platform/compliance/ReceivingComplianceGate.java`, `ComplianceDecision.java`, `LotReleaseBlocker.java`; `compliance/ReceivingComplianceGateService.java`, `compliance/LotHoldService.java`; part of `V35` (table `compliance.lot_hold`) — add to the same migration file
- Modify: `procurement/GoodsReceiptService.java`, `inventory/LotStatusService.java`, `db/migration/V36__grn_compliance_columns.sql` (new)
- Test: `src/test/java/com/pms/compliance/ReceivingComplianceGateServiceUnitTest.java`, `src/test/java/com/pms/compliance/LotHoldServiceUnitTest.java`, `src/test/java/com/pms/procurement/GoodsReceiptComplianceIT.java`, `src/test/java/com/pms/architecture/StandaloneArchitectureTest.java` (extend)

**Interfaces:**
- Consumes: Task 1 `HalalCertRule`, Task 2 `ProcessProfileService.getFor`, Plan-1 `RuleRunner.run`, Task 4 `HalalCertificateService.activeCertWindows`, `ItemCompliance` lookup, `LotStatusService.transitionStatus(UUID lotId, UUID factoryId, String targetStatus, String sourceDocType, UUID sourceDocId, String reason)` (public, `Propagation.MANDATORY`).
- Produces:
  - `record ComplianceDecision(boolean blocked, List<String> flagCodes, UUID traceId)` with static `ComplianceDecision.ok()`.
  - `interface ReceivingComplianceGate { ComplianceDecision check(UUID factoryId, UUID itemId, UUID supplierId, UUID receiptLineId, LocalDate receiptDate); void openHold(UUID factoryId, UUID lotId, UUID receiptLineId, ComplianceDecision decision); }`
  - `interface LotReleaseBlocker { Optional<String> blockReason(UUID lotId); }` (empty = may release).
  - Table `compliance.lot_hold(id, audit cols, factory_id, lot_id uuid not null unique, receipt_line_id uuid, flag_codes text not null, trace_id uuid, status varchar(12) check in ('OPEN','OVERRIDDEN'), override_reason varchar(500), overridden_by uuid, overridden_at timestamptz)`.
  - `V36`: `alter table proc.goods_receipt_line add column compliance_flags text` (comma-separated flag codes, null = not held).
- Behavior: `check` returns `ok()` when the item is not `halal_required` (no trace). Otherwise it runs `HalalCertRule` with the profile from `getFor(factoryId, "HALAL_CERT_GATE", itemId, receiptDate)` and subject `("RECEIPT_LINE", receiptLineId)`; `blocked` is true when any flag has severity BLOCK. A missing profile is a configuration error → `BusinessRuleException("HALAL_PROFILE_MISSING", …)` so posting fails loudly rather than letting the lot through. `GoodsReceiptService.post`: per line, call `gate.check(...)` (through `ObjectProvider<ReceivingComplianceGate>`, absent = ok); initial lot status is `QUARANTINE` when `needsQc || decision.blocked()`; after the lot exists and `decision.blocked()`, call `gate.openHold(...)` and save `compliance_flags`. `LotStatusService.transitionStatus` to `AVAILABLE` first asks every `LotReleaseBlocker` (via `ObjectProvider`/list); a non-empty reason → `BusinessRuleException("LOT_ON_COMPLIANCE_HOLD", reason)`. `LotHoldService implements LotReleaseBlocker` returns a reason while the lot's hold is `OPEN`.

- [ ] **Step 1: Write failing tests.** Gate unit test with fakes (profile service, cert source, item flag source, `RuleRunner` over an in-memory trace list): item not Halal-required → `ok()`, no trace; required and no certs → blocked with `HALAL_CERT_MISSING`, one trace written; expired → `HALAL_CERT_EXPIRED`; valid → not blocked; valid but expiring soon → not blocked, flags include `HALAL_CERT_EXPIRING_SOON`; no profile → `BusinessRuleException` code `HALAL_PROFILE_MISSING`. `LotHoldServiceUnitTest`: `blockReason` non-empty for OPEN, empty for OVERRIDDEN and for no hold; `openHold` twice for one lot is idempotent. `GoodsReceiptComplianceIT` (Docker): post a GRN for a Halal-required item with no cert → lot status `QUARANTINE` and a `lot_hold` row; a QC pass on that lot → 422 `LOT_ON_COMPLIANCE_HOLD`; GRN line without `lot_no` posts without error. Extend `StandaloneArchitectureTest`: procurement may use `com.pms.platform.compliance..`; `com.pms.compliance` may not use `com.pms.procurement`.
- [ ] **Step 2: Run** `./mvnw test -Dtest=ReceivingComplianceGateServiceUnitTest,LotHoldServiceUnitTest` → FAIL.
- [ ] **Step 3: Implement** the interfaces, services, migration additions, and the two small edits in `GoodsReceiptService` and `LotStatusService`. Keep the `GoodsReceiptService` change to the per-line block that already computes `needsQc`.
- [ ] **Step 4: Run** unit tests, `StandaloneArchitectureTest`, `ProcurementOwnershipTest`, `InventoryOwnershipTest`, and the full non-Docker suite → PASS. Compile the IT.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "Halal receiving gate and lot hold"`.

### Task 6: Halal hold override

**Files:**
- Modify: `compliance/LotHoldService.java`, `compliance/ComplianceController.java`
- Test: `src/test/java/com/pms/compliance/LotHoldOverrideUnitTest.java`, extend `ComplianceApiIT`

**Interfaces:**
- Consumes: Task 5 `LotHoldService`, `LotStatusService.transitionStatus`, `AuditService`, `IdempotencyService`.
- Produces: `POST /api/v1/compliance/lot-holds/{lotId}/override` body `{reason}` (needs `HALAL_OVERRIDE`, `Idempotency-Key` required); `GET /api/v1/compliance/lot-holds?factoryId=&status=` (`HALAL_VIEW`). `LotHoldService.override(UUID lotId, UUID actor, String reason)`: reason required (min 10 chars), marks OVERRIDDEN, then transitions the lot to `AVAILABLE` only if it is not also waiting for QC (lot with an OPEN incoming inspection stays `QUARANTINE`); audits `HALAL_HOLD_OVERRIDDEN`.

- [ ] **Step 1: Write failing tests**: blank or short reason rejected; override of an OPEN hold marks OVERRIDDEN and records actor and time; second override is a no-op returning the same state; unknown lot → `NotFoundException`; lot with open QC stays quarantined (use a fake `LotQuery`/QC-open check).
- [ ] **Step 2: Run** `./mvnw test -Dtest=LotHoldOverrideUnitTest` → FAIL. **Step 3: Implement.** For "open QC" use the existing `LotQuery.find(UUID)` status plus the QC seam: add `boolean hasOpenIncomingInspection(UUID lotId)` to `com.pms.platform.qc.IncomingQcGate` and implement it in `qc.IncomingQcGateService` (query `qc.inspection` where `lot_id = ? and status = 'OPEN'`).
- [ ] **Step 4: Run** → PASS plus full non-Docker suite. **Step 5: Commit** `git add -A fms-backend && git commit -m "Halal hold override"`.

### Task 7: Engine-backed intake checks on incoming inspections

**Files:**
- Create: `db/migration/V37__qc_inspection_checks.sql`, `qc/IntakeCheckService.java`, `qc/IntakeCheckController.java`
- Modify: `qc/InspectionService.java` (completion path, around the PASSED/CONDITIONAL → `AVAILABLE` transition), `src/test/java/com/pms/architecture/QcOwnershipTest.java` (add `inspection_check` to the table regex)
- Test: `src/test/java/com/pms/qc/IntakeCheckServiceUnitTest.java`, `src/test/java/com/pms/qc/IntakeCheckApiIT.java`

**Interfaces:**
- Consumes: `RuleRunner.run`, `AqlSamplingRule`/`AqlInput`, `WaterActivityRule`/`WaterActivityInput` (Task 1), `ProcessProfileService.getFor`, existing `InspectionService` and `QcInspectionCompletedEvent`.
- Produces: table `qc.inspection_check(id, audit cols, inspection_id uuid not null, rule_code text not null, trace_id uuid not null, flag_codes text not null, blocking boolean not null)`; endpoints `POST /api/v1/qc/inspections/{id}/checks/aql` body `{sampleSize, defectiveUnits, deviceTime}` and `POST /api/v1/qc/inspections/{id}/checks/water-activity` body `{aw, moisturePct, deviceTime}` (both `QC_INSPECT`, `Idempotency-Key` optional), `GET /api/v1/qc/inspections/{id}/checks` (`QC_VIEW`). Each check resolves its profile with `getFor(factoryId, ruleCode, inspection.itemId, today)`, runs the rule with subject `("LOT", lotId)` (or `("RECEIPT_LINE", subjectId)` when no lot), stores a row with `blocking = any BLOCK flag`. `InspectionService.complete`: when the requested outcome is PASSED or CONDITIONAL and the inspection has a blocking check, throw `BusinessRuleException("BLOCKING_CHECK_FAILED", …)` unless the caller holds `QC_OVERRIDE` and supplies a note; FAILED is always allowed.

- [ ] **Step 1: Write failing tests**: `IntakeCheckServiceUnitTest` with fakes — AQL 50/3 stores a blocking check with `LOT_REJECTED_RETURN`; AQL 50/1 stores non-blocking `LOT_ACCEPTED`; water-activity 0.9 stores blocking `REQUIRES_REDRYING`; 0.4 stores non-blocking; check on a COMPLETED inspection → `ConflictException`; missing profile → `BusinessRuleException("PROFILE_MISSING", …)`; `canComplete(inspectionId, outcome, hasOverride)` is false for PASSED with a blocking check and no override, true with override, true for FAILED, true with no checks (existing behavior unchanged). `IntakeCheckApiIT` (Docker): full flow — failed AQL blocks PASS (422), a user with `QC_OVERRIDE` can pass with a note, FAILED works.
- [ ] **Step 2: Run** `./mvnw test -Dtest=IntakeCheckServiceUnitTest,QcOwnershipTest` → FAIL. **Step 3: Implement** the migration, service, controller, and the guard call in `InspectionService.complete`. **Step 4: Run** the unit tests, full non-Docker suite, and existing QC tests → PASS; compile ITs.
- [ ] **Step 5: Commit** `git add -A fms-backend && git commit -m "engine-backed intake checks"`.

### Task 8: Seed example profiles and verify the slice

**Files:**
- Create: `docs/domain/seed-profiles.md` (parameter tables below, marked as example seed values, not legal limits)
- Test: `src/test/java/com/pms/engine/SeedProfilesDocTest.java` (none required if the doc has no code; skip the test and say so)

**Interfaces:**
- Consumes: all earlier tasks. Produces: a documented set of profile params used for manual and IT setup: `HALAL_CERT_GATE` `{expiringSoonDays: 30}`; `WATER_ACTIVITY` `{shelfStableBelow: 0.60, moldRiskMax: 0.85, moistureMaxPct: 12}`; `AQL_SAMPLING` `{acceptMaxDefectPct: 2.0, conditionalMaxDefectPct: 4.0}`.

- [ ] **Step 1: Write the doc** with the three tables, one line each stating they are example values to be approved through the profile flow.
- [ ] **Step 2: Final verification.** `./mvnw test "-Dtest=!*IT,!SsccTest"` → all pass; `./mvnw -q test-compile` → no errors; if Docker is available run `./mvnw test -Dtest=GoodsReceiptComplianceIT,IntakeCheckApiIT,ProfileApiIT,ComplianceApiIT` → pass, otherwise record "not run".
- [ ] **Step 3: Commit** `git add -A docs fms-backend && git commit -m "seed profile examples for intake"`.

---

## Self-Review Notes

- Spec coverage: Halal cert gate at receiving for ingredients and packaging (T1, T4, T5), override (T6), AQL + `a_w` at receiving through the engine (T1, T7), approval-routed profile activation (T3, closes plan-1 gap), profile resolution (T2). BPOM metadata, segregation, dossiers, formulation, packing, FEFO, trace graph: later plans.
- Type check: `ComplianceDecision`, `ReceivingComplianceGate`, `LotReleaseBlocker`, `CertWindow`, `HalalCertInput`, `WaterActivityInput`, `ProcessProfileService.getFor/resolveActive` use the same names in every task that touches them.
- Known gaps carried: re-check of an expiring cert before issue to production (out of scope here); no web/mobile screens.
