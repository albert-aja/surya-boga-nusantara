# P0-D: Approval Engine Consistency

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `NAMED` steps accept roles, and six document types approve through the shared engine.

**Architecture:** Follow `PurchaseOrderService`: submit calls `approvals.submit`, the existing approve and reject endpoints call `approveByDocument`/`rejectByDocument`, and an `ApprovalOutcomeHandler` applies the outcome. Endpoints and response shapes do not change.

**Tech Stack:** Java, Spring Boot, JDBC, Flyway, React.

**Spec:** `about_project.md` §5.1, "Approval engine consistency".

## Order and collisions

- Can start now. No file is shared with `packaging-p4`.
- Migration number: the next free one. `packaging-p4` holds V51, so use V52 or later and check again at merge; Flyway order must stay rising.
- `ApprovalsPage.test.tsx` is also changed on the old branch `claude/trusting-davinci-e0a821`.

## Decisions taken here

1. The doc type for standard cost is `STANDARD_REVISION`, the name notifications already use (the backlog says `STANDARD_COST`).
2. Documents already `SUBMITTED` get their request on first decision, not by a data migration.
3. One default single-step `ORG`-scope policy per type, mirroring today's permission.

## Global Constraints

- The submitter can never approve or reject their own document.
- Each type keeps its own reject outcome: cost rate, overhead rule, standard revision and supplier return go back to `DRAFT`; cost adjustment goes to `REJECTED`; NCR keeps its current behaviour.
- The engine publishes `ApprovalRequestedEvent`; remove the direct publish in each service so nobody is notified twice.

| Doc type | Permission | Scope rule | Service |
|---|---|---|---|
| `NCR` | `QC_NCR_APPROVE` | `DOCUMENT_LOCATION` | `qc/NcrService` |
| `SUPPLIER_RETURN` | `PROC_APPROVE` | `DOCUMENT_LOCATION` | `procurement/SupplierReturnService` |
| `COST_RATE` | `COST_STD_APPROVE` | `DOCUMENT_LOCATION` | `cost/CostRateService` |
| `OVERHEAD_RULE` | `COST_STD_APPROVE` | `DOCUMENT_LOCATION` | `cost/OverheadService` |
| `STANDARD_REVISION` | `COST_STD_APPROVE` | `DOCUMENT_LOCATION` | `cost/StandardCostService` |
| `COST_ADJUSTMENT` | `COST_ADJUST_APPROVE` | `DOCUMENT_LOCATION` | `cost/ProductionCostService` |

## Review Focus

- A document submitted before the change approves in one call.
- With a two-step policy, the approve endpoint returns the document still `SUBMITTED`; the screen must not claim approval.
- Cancelling a submitted supplier return also cancels its request.
- A failed handler (content hash mismatch, cost no longer `FINAL`) rolls back the decision.
- A role with no active holder in scope: the step stays pending and says who is needed.

---

### Task 1: Roles as named approvers

**Files:**
- Modify: `approval/ApprovalServiceImpl.java` (`isEligibleToDecide`, `requiredApprovalsForStep`, `decide`)
- Test: `approval/NamedRoleApproverIT.java`

**Interfaces:**
- Produces: a `NAMED` approver row matches when `staffProfileId` is the actor, or the actor holds `roleId` through a grant that covers the request's factory or warehouse (read from `iam.staff_scope_grant`, behind a `platform/scope` port).
- Produces: `PARALLEL_ALL` + `NAMED` completes when every named person has approved and every named role has an approving holder, and approvals reach `minApprovals`.

- [ ] **Step 1:** Failing tests: `aRoleHolderCanApprove`, `aHolderInAnotherFactoryCannot`, `aRoleHolderWhoSubmittedCannot`, `parallelAllWaitsForEveryRole`, `twoHoldersOfOneRoleDoNotFillASecondRole`, `theInboxListsItForRoleHolders`.
- [ ] **Step 2:** `./mvnw test -Dtest=NamedRoleApproverIT` → FAIL. **Step 3:** Implement. **Step 4:** `./mvnw test -Dtest=*Approval*,NamedRoleApproverIT` → PASS.
- [ ] **Step 5:** `git commit -m "approval: roles can be named approvers"`

### Task 2: Policies and the late-request helper

**Files:**
- Create: `db/migration/V<next>__approval_doc_types.sql`
- Modify: `approval/ApprovalService.java`, `ApprovalServiceImpl.java`
- Test: `approval/ApprovalServiceUnitTest.java` (or the existing service test)

**Interfaces:**
- Produces: `void ApprovalService.ensurePending(ApprovalSubmitCommand command)`: submits only when the document has no request at all.
- Produces: six policies and steps, ids `a4000000-…-0000000000NN` / `b4000000-…` continuing from the highest used.

- [ ] **Step 1:** Failing tests: `ensurePendingSubmitsOnce`, `ensurePendingLeavesAResolvedRequestAlone`, `eachNewDocTypeHasAnActivePolicy`.
- [ ] **Step 2–4:** fail, implement, PASS. **Step 5:** `git commit -m "approval: policies for six more document types"`

### Tasks 3–8: One document type each

Order: `SUPPLIER_RETURN`, `NCR`, `COST_RATE`, `OVERHEAD_RULE`, `STANDARD_REVISION`, `COST_ADJUSTMENT`.

**Files (per type):**
- Create: `<module>/<Type>ApprovalHandler.java`
- Modify: the service in the table
- Test: `<module>/<Type>ApprovalIT.java`

**Interfaces (per type):**
- Consumes: `ensurePending`, `approveByDocument(docType, id, note, "WEB", null)`, `rejectByDocument(docType, id, reason, "WEB", null)`.
- Produces: package-private `completeApproval(UUID id, UUID decidedBy, String note)` and `completeRejection(UUID id, UUID decidedBy, String reason)` holding today's approve and reject bodies; the public methods keep their permission and status checks.

- [ ] **Step 1:** Failing tests: `submitCreatesAPendingRequest`, `theOldEndpointApprovesThroughTheEngine`, `theGenericInboxApprovesIt` (document effect applied), `theSubmitterIsRefused`, `rejectGivesTheSameStatusAsBefore`, `aPreExistingSubmittedDocumentCanBeApproved`. NCR adds one test per disposition; supplier return adds `cancelCancelsTheRequest`.
- [ ] **Step 2:** → FAIL. **Step 3:** Implement. **Step 4:** `./mvnw test -Dtest=*<Type>*` → PASS.
- [ ] **Step 5:** `git commit -m "<module>: approve <type> through the shared engine"`

### Task 9: Web

**Files:**
- Modify: `fms-web/src/features/approvals/ApprovalsPage.tsx` (`DOC_TYPES`), the policy approver editor, the six detail screens' success messages
- Test: `features/approvals/ApprovalsPage.test.tsx`

- [ ] **Step 1:** Failing tests: `filtersByEveryDocType`, `addsARoleApproverToANamedStep`, and per screen where status can stay pending: `saysWaitingForTheNextApprover`.
- [ ] **Step 2–4:** fail, implement, `npx vitest run && npx eslint . && npm run build` → PASS.
- [ ] **Step 5:** `git commit -m "web: all document types in approvals"`

## Closing check

- [ ] `./mvnw clean test` → BUILD SUCCESS.
- [ ] Tick the approval line in `about_project.md` §5.1.
