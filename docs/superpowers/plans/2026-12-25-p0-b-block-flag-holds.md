# P0-B: BLOCK Process Flags Hold Lots and Work Orders

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A `BLOCK` result from a process check quarantines the lot, or stops the work order completing, until a later check of the same rule passes.

**Architecture:** The latest trace per rule code for a subject is the truth; nothing new is stored. `ProcessCheckService` quarantines on the spot; a `LotReleaseBlocker` and a completion check read the latest traces.

**Tech Stack:** Java, Spring Boot, JDBC, JUnit 5, Testcontainers.

**Spec:** `about_project.md` §5.1 (the part noted "auto-quarantine on BLOCK flags was not added").

## Order and collisions

- Start **after `packaging-p4` is merged**: it changes `LotReleaseGuard`, `LotStatusService`, `WorkOrderExecutionService` and `InventoryLotReleaser`.
- Run before or after P0-C, not at the same time: both edit `WorkOrderExecutionService`.
- No migration.

## Decisions taken here

1. Applies to every rule run through `/process/rule-checks`, for subject types `LOT` and `WORK_ORDER`. `EQUIPMENT`, `WAREHOUSE` and `BATCH` results stay advisory.
2. Always on. No per-profile switch.
3. A passing re-check removes the block but does not release the lot; a person releases it.

## Global Constraints

- A `REJECTED` or `EXPIRED` lot is never moved back to `QUARANTINE`.
- The check result saves even when the lot cannot change status.
- "Latest" means greatest `server_received_at`, not device time.

## Review Focus

- A late offline retry of an old failing check after a newer pass: order by server time, so it blocks again. That is accepted; the test pins it.
- A check for a lot already `QUARANTINE`: no second status audit entry.
- Two rules on one lot, one passes, one still blocks: still blocked.
- A lot held in two factories: the status is shared, so it quarantines for both.
- A work order with a blocking check can still record output and scrap; only completion is refused.

---

### Task 1: Latest blocking rules for a subject

**Files:**
- Modify: `engine/trace/CalculationTraceReader.java` and its JDBC implementation
- Test: `engine/trace/CalculationTraceReaderIT.java`

**Interfaces:**
- Produces: `List<String> CalculationTraceReader.blockingRuleCodes(String subjectType, UUID subjectId, Set<String> ruleCodes)`, sorted; a code is listed when its newest trace has a flag with severity `BLOCK`.

- [ ] **Step 1:** Failing tests: `listsARuleWhoseNewestTraceBlocks`, `dropsItAfterAPass`, `keepsOtherRulesBlocking`, `ignoresRulesNotAsked`.
- [ ] **Step 2:** `./mvnw test -Dtest=CalculationTraceReaderIT` → compilation failure.
- [ ] **Step 3:** Implement with `distinct on (rule_code) ... order by rule_code, server_received_at desc` and a jsonb test on `flags`.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5:** `git commit -m "engine: find the rules still blocking a subject"`

### Task 2: Quarantine and block release

**Files:**
- Modify: `process/ProcessCheckService.java`
- Create: `process/ProcessCheckReleaseBlocker.java`
- Test: `process/ProcessCheckServiceUnitTest.java`, `process/ProcessHoldIT.java`

**Interfaces:**
- Consumes: Task 1; `LotStatusService.transitionStatus(lotId, factoryId, "QUARANTINE", "PROCESS_CHECK", traceId, ruleCode)`.
- Produces: `ProcessCheckReleaseBlocker implements LotReleaseBlocker`; reason text `"Process check still failing: " + String.join(", ", codes)`. Override `useBlockReason` to return the same reason.

- [ ] **Step 1:** Failing tests: `aBlockOnALotQuarantinesIt`, `aWarningDoesNot`, `aRejectedLotStaysRejected`, `releaseIsRefusedUntilTheRuleIsRerunAndPasses`, `aBlockedLotCannotBeReserved`.
- [ ] **Step 2:** `./mvnw test -Dtest=ProcessCheckServiceUnitTest,ProcessHoldIT` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Same command plus `StandaloneArchitectureTest` → PASS. Use a port in `platform` if the test forbids `process` → `inventory`.
- [ ] **Step 5:** `git commit -m "process: a BLOCK result holds the lot"`

### Task 3: Block work order completion

**Files:**
- Modify: `wo/WorkOrderExecutionService.java` (`complete`)
- Test: `wo/WorkOrderProcessHoldIT.java`

**Interfaces:**
- Consumes: Task 1, with `subjectType = "WORK_ORDER"`.
- Produces: `BusinessRuleException("PROCESS_CHECK_BLOCKING", "Process check still failing: <codes>. Re-run it before completing the work order")`.

- [ ] **Step 1:** Failing tests: `completionIsRefusedWithABlockingCheck`, `completionSucceedsAfterAPassingRerun`, `replayingACompletedKeyStillReturnsTheOrder`.
- [ ] **Step 2:** `./mvnw test -Dtest=WorkOrderProcessHoldIT` → FAIL.
- [ ] **Step 3:** Put the check after the idempotency replay and the `IN_PROGRESS` check.
- [ ] **Step 4:** `./mvnw clean test` → BUILD SUCCESS.
- [ ] **Step 5:** `git commit -m "wo: a failing process check stops completion"`; update the note in `about_project.md` §5.1.
