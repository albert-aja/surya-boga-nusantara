# Flat Print P2a — Packaging Spec Backend Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the backend for packaging specs: versioned, approved specs per finished SKU and market, approved plant print profiles, and a proof API that returns the 5-layer payload the P1 renderer draws, plus a dev seed so the screens in P2b have data.

**Architecture:** A new `packaging` module, modelled on the BOM module: JDBC tables in a `packaging` schema, an org-wide `DRAFT → IN_REVIEW → ACTIVE → SUPERSEDED/RETIRED` version lifecycle, and approval through the existing approval engine (document types `PACKAGING_SPEC` and `PLANT_PRINT_PROFILE`). The proof resolver assembles layers 1–5 on the server from the spec, the plant print profile, item and compliance data (through existing seams) and the lot. It never stores a copy of BPOM, Halal or GTIN data.

**Tech Stack:** Java 21, Spring Boot, Jackson 3 (`tools.jackson`), JDBC, Flyway (new `V47`), JUnit 5, AssertJ, MockMvc, Testcontainers (`PostgresIT`).

**Spec:** `docs/superpowers/specs/2026-12-19-flat-print-packaging-design.md` (project P2, backend half). P2b (web screens) gets its own plan once this API exists. Slot and payload names: `docs/domain/packaging-coordinate-maps.md`; the web payload type is `FlatPrintPayload` in `fms-web/src/features/flatprint/types.ts`.

## Global Constraints
- Migrations are append-only. The next number is `V47`; the latest is `V46`.
- The module is `com.pms.packaging`. It reaches other modules only through: `platform.*` seams, `com.pms.item.ItemQuery` / `ItemInfo`, `com.pms.inventory.InventoryTraceQuery`, and `com.pms.approval`. No dependence on `wo`, `procurement`, `qc`, `org`, `iam`, `packing`, `compliance`, `coldchain`, `trace`, `process`, `cost`, `bom`, `routing`. Nothing outside `packaging` may depend on it. ArchUnit stays green.
- Permissions: `PACKAGING_VIEW`, `PACKAGING_MANAGE` (organization-wide), `PACKAGING_APPROVE` (organization-wide). `SUPER_ADMIN` gets all three; `FACTORY_MANAGER` and `VIEWER` get `PACKAGING_VIEW`.
- Maker is not checker: the approval policies set `allow_same_approver = false`. A draft can be edited only by the person who created it.
- The proof payload keys are exactly the web `FlatPrintPayload`: top level `spec_status, sample, brand, layout_family, flavor_code, market, gtin`, then `1_plant`, `2_flavor_recipe`, `3_pack_size`, `4_market_region`, `5_live_overprint`; inner names snake_case. It also carries one extra object `proof_meta` that the renderer ignores.
- `spec_status` is `"ACTIVE"` only for an `ACTIVE` version; every other status gives `"DRAFT"`. `sample` comes from the version.
- `bpom_md`, the Halal flag and the GTIN are never stored in a spec: `bpom_md` and `show_halal_front` come from `LotComplianceLookup.forItem(itemId)`, the GTIN from `ItemInfo.gtin()`. On a market other than `DOMESTIC_ID`, the proof sets `bpom_md`, `sni_standard_back` and `bpom_qr_payload` to `null` whatever is stored.
- Markets: `DOMESTIC_ID` or `EXPORT_` plus two capital letters (`EXPORT_SG`).
- Layout families and their brand: `POP_ART_POUCH_V1` = `VELO` (weight), `BATIK_WHITE_GROUND_V1` = `LOKA` (weight), `WRAP_LABEL_PET_V1` = `TEYA` (volume).
- Known handling codes: `RESEAL`, `DRY_PLACE`, `BIN`, `COLD`, `SHAKE` (the same as the web `HANDLING_LABELS`).
- Error codes (HTTP 422 unless noted): `SPEC_CONTENT_INVALID`, `EXPORT_MARKS_PRESENT`, `SPEC_INCOMPLETE`, `SPEC_ITEM_INVALID`, `PACKAGING_ITEM_INVALID`, `PLANT_PRINT_PROFILE_MISSING`, `PLANT_CODE_MISMATCH`, `PLANT_FACTORY_MISMATCH`, `LOT_PLANT_UNKNOWN`, `PLANT_CODE_IN_USE` (409), status conflicts 409, not found 404, no permission 403.
- Backend tests: `./mvnw -q test "-Dtest=!*IT"` for unit tests; ITs need Docker (`-Dtest=<Name>`). Before any Maven run, make sure no other Maven process uses `fms-backend/target`.

## Review Focus
1. **An Export spec that carries `sni_standard_back` or `bpom_qr_payload`:** refused at save (`EXPORT_MARKS_PRESENT`); and if such content already sits in the table, the proof still returns `null` for all three domestic values. Tasks 2 and 5.
2. **A lot with no clear plant** (stock in two factories, no producing work order, no receipt): `LOT_PLANT_UNKNOWN`, never a guess. A lot produced in factory B, now held in A: the plant is B. Task 5.
3. **Approval edge cases:** approving your own submission, approving a version that is not `IN_REVIEW`, and a second version going `ACTIVE`: exactly one `ACTIVE` version per spec, enforced by the database too. Tasks 1 and 3.
4. **A half-finished draft:** can be saved (valid shape) but not submitted; `SPEC_INCOMPLETE` names every missing field, including a missing bilingual text, a non-EAN-13 GTIN and a missing BPOM number for a Domestic spec. Tasks 2 and 3.
5. **A proof of a non-`ACTIVE` or sample version:** says `spec_status: "DRAFT"` and `sample: true`; a superseded version is never labelled `ACTIVE`. Task 5.

---

### Task 1: Schema, permissions, approval policies, module rules

**Files:**
- Create: `fms-backend/src/main/resources/db/migration/V47__packaging_specs.sql`
- Modify: `fms-backend/src/test/java/com/pms/architecture/StandaloneArchitectureTest.java`
- Test: `fms-backend/src/test/java/com/pms/packaging/PackagingSchemaIT.java`

**Interfaces (Produces, the tables later tasks use):**
```sql
create schema if not exists packaging;
create table packaging.spec (
    id uuid primary key, item_id uuid not null, packaging_item_id uuid,
    market varchar(12) not null check (market ~ '^(DOMESTIC_ID|EXPORT_[A-Z]{2})$'),
    current_version_id uuid, created_by uuid, created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(), version bigint not null default 0,
    unique (item_id, market));
create table packaging.spec_version (
    id uuid primary key, spec_id uuid not null references packaging.spec(id), version_no int not null,
    status varchar(12) not null check (status in ('DRAFT','IN_REVIEW','ACTIVE','SUPERSEDED','RETIRED')),
    sample boolean not null default false, content jsonb not null, effective_from date not null,
    created_by uuid not null, submitted_by uuid, approved_by uuid, decided_at timestamptz,
    decision_note varchar(500), created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(), version bigint not null default 0,
    unique (spec_id, version_no));
create unique index ux_spec_one_active on packaging.spec_version (spec_id) where status = 'ACTIVE';
create table packaging.plant_profile (
    id uuid primary key, factory_id uuid not null,
    plant_code varchar(8) not null check (plant_code ~ '^[A-Z]{2,8}$'), version_no int not null,
    status varchar(12) not null check (status in ('DRAFT','IN_REVIEW','ACTIVE','SUPERSEDED','RETIRED')),
    sample boolean not null default false, company_name varchar(150) not null,
    address_lines jsonb not null, halal_cert_id varchar(60), shared_line_allergens jsonb not null,
    effective_from date not null, created_by uuid not null, submitted_by uuid, approved_by uuid,
    decided_at timestamptz, decision_note varchar(500), created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(), version bigint not null default 0,
    unique (factory_id, version_no));
create unique index ux_plant_one_active_per_factory on packaging.plant_profile (factory_id) where status = 'ACTIVE';
create unique index ux_plant_code_one_active on packaging.plant_profile (plant_code) where status = 'ACTIVE';
```
plus `iam.permission` rows for the three permissions, `iam.role_permission` grants (as in Global Constraints), and two `approval.policy` + `approval.policy_step` pairs copied from `V35` with new ids: policy `a4000000-0000-0000-0000-000000000007` / step `b4000000-0000-0000-0000-000000000007` for `PACKAGING_SPEC`, and `…0008` for `PLANT_PRINT_PROFILE`, both `scope_type 'ORG'`, `allow_same_approver false`, step permission `PACKAGING_APPROVE`, scope rule `ORG`.

Architecture rules to add (names exact), each in the style of the existing rules around `coldChainUsesOnlyPublicApis`:
- `packagingUsesOnlyPublicApis`: no class in `com.pms.packaging..` depends on `com.pms.wo..`, `procurement`, `qc`, `org`, `iam`, `packing`, `compliance`, `coldchain`, `trace`, `process`, `cost`, `bom`, `routing`.
- `packagingUsesOnlyPublicItemAndInventoryApis`: from `packaging`, the only `com.pms.item..` classes are `ItemQuery` and `ItemInfo`, and the only `com.pms.inventory..` classes are `InventoryTraceQuery` and its nested types (copy the shape of `inventoryUsesOnlyThePublicItemApi`).
- `nobodyDependsOnPackaging`: no class outside `com.pms.packaging..` depends on it.
These rules pass trivially until the module has code; they are added now so every later task is checked.

- [ ] **Step 1: Write the failing IT** `PackagingSchemaIT` (extends `PostgresIT`, `JdbcTemplate`, fixture helpers as in `LotLookupsIT`):
  - `marketMustBeDomesticOrTwoLetterExport`: inserts with `DOMESTIC_ID` and `EXPORT_SG` succeed; `EXPORT_SINGAPORE`, `EXPORT_sg` and `RETAIL` each throw `DataIntegrityViolationException`.
  - `oneSpecPerItemAndMarket`: a second row for the same item and market fails; the same item with another market is fine.
  - `onlyOneActiveVersionPerSpec`: two `ACTIVE` versions of one spec fail; `ACTIVE` plus `SUPERSEDED` is fine.
  - `onlyOneActivePlantProfileForAFactoryAndForACode`: two `ACTIVE` profiles for one factory fail; two `ACTIVE` profiles with the same `plant_code` in different factories fail; a `DRAFT` with the same code is fine.
  - `grantsAndPolicies`: `SUPER_ADMIN` has all three permissions; `FACTORY_MANAGER` and `VIEWER` have only `PACKAGING_VIEW`; `approval.policy` has an `ACTIVE` policy for each of `PACKAGING_SPEC` and `PLANT_PRINT_PROFILE`, each with a step requiring `PACKAGING_APPROVE`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=PackagingSchemaIT`. Expected: FAIL (schema `packaging` does not exist).
- [ ] **Step 3: Implement** `V47` and the three architecture rules.
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=PackagingSchemaIT,StandaloneArchitectureTest`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging: schema, permissions, approval policies, module rules"`.

### Task 2: Spec content rules (pure)

**Files:**
- Create: `fms-backend/src/main/java/com/pms/packaging/LayoutFamilies.java`, `SpecContentValidator.java`
- Test: `fms-backend/src/test/java/com/pms/packaging/SpecContentValidatorTest.java`

**Interfaces (Produces, package-private in `com.pms.packaging`):**
```java
final class LayoutFamilies {
    record Family(String code, String brand, boolean volume) { }
    static Optional<Family> find(String code);
    static Set<String> codes();                       // the three families
}
final class SpecContentValidator {
    static final Set<String> KNOWN_HANDLING = Set.of("RESEAL","DRY_PLACE","BIN","COLD","SHAKE");
    static boolean isDomestic(String market);          // "DOMESTIC_ID".equals(market)
    /** Shape only. Throws BusinessRuleException SPEC_CONTENT_INVALID or EXPORT_MARKS_PRESENT. */
    static void validateShape(String market, JsonNode content);
    /** Fields a submit still needs; empty when complete. Names like "ingredients_text.en", "nutrition.rows". */
    static List<String> missingForSubmit(String market, JsonNode content);
}
```
**Content shape** (stored in `spec_version.content`; the exact top-level keys, nothing else):
`brand`, `layout_family`, `flavor_code`, `2_flavor_recipe` {`flavor_name`{id,en}, `ingredients_text`{id,en}, `allergens_bold`{id:[],en:[]}, `nutrition`{`serving_size`, `rows`[{`label`{id,en}, `per_100`, `per_serving`, `akg_pct`}]}}, `3_pack_size` {`size_code`, `net_weight_display` or `net_volume_display`, `servings_per_pack`}, `4_market_region` {`languages`[], `regulatory`{`sni_standard_back`, `bpom_qr_payload`}, `handling_icons`[], `consumer_care`{id,en}, `importer`, `product_of`}.

Shape rules: an unknown key at any of these levels is invalid (a typo must fail); `layout_family` is known and `brand` is its brand; `flavor_code` matches `^[A-Z0-9_]{2,40}$`; a volume family has `net_volume_display` and no weight, the others the reverse; `servings_per_pack` is an integer at least 1; `languages` is 1 or 2 distinct values from `id`, `en`; every string is at most 2000 characters (display fields 20); on a market that is not `DOMESTIC_ID`, `sni_standard_back` and `bpom_qr_payload` must be null or absent, else `EXPORT_MARKS_PRESENT`. Missing optional parts are allowed in a draft.

Submit rules (`missingForSubmit`): for each declared language, `ingredients_text.<lang>` and `consumer_care.<lang>` are non-blank; `nutrition.serving_size` is non-blank; `nutrition.rows` has at least one row, each with a label in the first declared language and a `per_serving`; Domestic rows also have `akg_pct`, Export rows `per_100`; `handling_icons` has at least one and every code is known; Domestic has `sni_standard_back` and a `bpom_qr_payload` of at most 300 characters; Export has `importer` and `product_of`.

- [ ] **Step 1: Write the failing tests** (`SpecContentValidatorTest`, a `validLoka()` helper builds a complete Domestic Loka content as `JsonNode`):
  - `completeDomesticContentPasses`: `validateShape` does not throw and `missingForSubmit` is empty.
  - `unknownKeysAreRejected`: a misspelled `ingredient_text` throws `SPEC_CONTENT_INVALID`; so does an unknown key inside `nutrition` and inside `regulatory`.
  - `layoutAndBrandMustAgree`: `BATIK_WHITE_GROUND_V1` with `brand: "VELO"` and an unknown family each throw.
  - `volumeFamilyNeedsVolumeDisplay`: a Teya content with `net_weight_display` throws; a Velo content with `net_volume_display` throws.
  - `shapeLimits`: `servings_per_pack` 0, languages `["id","id"]`, `["fr"]`, and a 2001-character string each throw.
  - `exportMustNotCarryDomesticMarks`: market `EXPORT_SG` with `sni_standard_back` set throws `EXPORT_MARKS_PRESENT`; the same with only `bpom_qr_payload` set throws it too; with both null it passes.
  - `draftMayBeIncomplete`: content with an empty `nutrition.rows` and no handling icons passes `validateShape`.
  - `submitNamesEveryMissingField`: a bilingual content with `ingredients_text.en` blank gives a list containing `"ingredients_text.en"`; empty rows give `"nutrition.rows"`; an unknown handling code `"WAT"` gives `"handling_icons.WAT"`; a Domestic content with no QR gives `"bpom_qr_payload"`; a 301-character QR gives `"bpom_qr_payload"`; an Export content with no importer gives `"importer"`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=SpecContentValidatorTest`. Expected: compile failure.
- [ ] **Step 3: Implement** both classes (pure; validation walks the `JsonNode` tree; throw `com.pms.platform.web.BusinessRuleException(code, message)` with the field in the message).
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging: spec content rules"`.

### Task 3: Spec lifecycle (service, approval handler, controller)

**Files:**
- Create in `fms-backend/src/main/java/com/pms/packaging/`: `SpecService.java`, `SpecApprovalHandler.java`, `SpecController.java`, `SpecDtos.java`
- Test: `fms-backend/src/test/java/com/pms/packaging/SpecLifecycleIT.java`

**Interfaces:**
- Consumes: Task 1 tables, Task 2 validators; `ScopeGuard.orgWide(permission)`, `ApprovalService.submit`, `approveByDocument`, `rejectByDocument` (document type `PACKAGING_SPEC`), `ApprovalOutcomeHandler`, `AuditService.record(action, entityType, entityId, factoryId, before, after)`, `ItemQuery.find(UUID)`, `LotComplianceLookup.forItem(UUID)`.
- Follow the BOM module's shape (`BomService`, `BomApprovalHandler`, `BomController`) for permission checks (`AccessDeniedException` for a missing org-wide permission), `requireCreator`, status conflicts (`ConflictException`), and `completeApproval` / `completeRejection` / `completeCancellation`.
- Produces (REST, base `/api/v1/packaging`, camelCase JSON):
  - `GET /specs?itemId=&brand=&flavorCode=&market=` (`PACKAGING_VIEW`) → `SpecSummary[]`: `{ id, itemId, itemCode, itemName, market, brand, flavorCode, sizeCode, packagingItemId, currentVersionNo, currentStatus, latestVersionNo, latestStatus, sample }` (`currentStatus` is `null` when no version is `ACTIVE`; `brand`, `flavorCode`, `sizeCode` come from the latest version's content).
  - `GET /specs/{id}` → `{ summary: SpecSummary, versions: VersionSummary[] }`, `VersionSummary` = `{ versionNo, status, sample, effectiveFrom, createdBy, submittedBy, approvedBy, decidedAt, decisionNote }`.
  - `POST /specs` (`PACKAGING_MANAGE`, 201) body `{ itemId, market, packagingItemId?, effectiveFrom, sample?, content }` → creates the spec and draft v1 → `SpecDetail`.
  - `POST /specs/{id}/versions` (201) body `{ effectiveFrom, sample?, content }` → draft v(n+1). `GET /specs/{id}/versions/{no}` → `VersionDetail` = `VersionSummary` + `content`. `PUT /specs/{id}/versions/{no}` body as above, `DRAFT` and creator only. `DELETE /specs/{id}/versions/{no}` (204) discards a draft; deleting the only version deletes the spec.
  - `POST /specs/{id}/versions/{no}/submit` (`PACKAGING_MANAGE`), `/approve` and `/reject` (`PACKAGING_APPROVE`, body `{ note }`, a reject needs a non-blank note), `/retire` (`PACKAGING_APPROVE`).
- Rules:
  - Create: `itemId` must be an existing `FINISHED_GOOD` (`SPEC_ITEM_INVALID`); `packagingItemId`, when given, an existing `PACKAGING` item (`PACKAGING_ITEM_INVALID`); `(itemId, market)` already present is a 409; content passes `validateShape`.
  - Submit: `missingForSubmit` is empty, and the item's GTIN passes `ean13` (13 digits, valid check digit), and a Domestic spec has `LotComplianceLookup.forItem(itemId).bpomRegNo()` non-null. Otherwise `SPEC_INCOMPLETE`, with every missing name in the message (`gtin`, `bpom_md`, and the content names). Then status `IN_REVIEW`, `ApprovalService.submit(new ApprovalSubmitCommand("PACKAGING_SPEC", versionId, "<item code> <market> v<n>", null, null, me, Map.of("market", market), null))`.
  - Approval (through the handler): the version becomes `ACTIVE`, any previous `ACTIVE` version of the spec becomes `SUPERSEDED`, `spec.current_version_id` points at the new one. Rejection: back to `DRAFT` with the note. Cancellation: back to `DRAFT`. Retire (an `ACTIVE` version): `RETIRED`, `current_version_id` null.
  - Audit actions: `PACKAGING_SPEC_CREATED`, `PACKAGING_SPEC_VERSION_CREATED`, `_UPDATED`, `_DISCARDED`, `_SUBMITTED`, `_APPROVED`, `_REJECTED`, `_RETIRED`.

- [ ] **Step 1: Write the failing IT** `SpecLifecycleIT` (`@AutoConfigureMockMvc`, `TestDecoderConfig`; fixture: org, legal entity, two factories, `FINISHED_GOOD` item with a valid GTIN, a `PACKAGING` item, `compliance.item_release_rule` with a `bpom_reg_no`; users `maker` and `checker` as `SUPER_ADMIN` / `ORG`, `viewer` as `VIEWER` / `FACTORY`, `factoryManager` as `FACTORY_MANAGER` / `FACTORY` (not org-wide)):
  - `createsASpecWithADraftFirstVersion`: 201, version 1 `DRAFT`; a second create for the same item and market is 409.
  - `refusesBadItemsAndContent`: a `RAW_MATERIAL` item gives `SPEC_ITEM_INVALID`; a non-packaging `packagingItemId` gives `PACKAGING_ITEM_INVALID`; an unknown layout gives `SPEC_CONTENT_INVALID`; an Export spec with `sni_standard_back` gives `EXPORT_MARKS_PRESENT`.
  - `onlyOrgWideManagersCanWrite`: `viewer` can `GET` and gets 403 on `POST`; `factoryManager` (not org-wide) gets 403 on `POST`.
  - `onlyTheCreatorEditsADraft`: `checker` gets 403 on `PUT`; after submit, `PUT` is 409.
  - `incompleteDraftsCannotBeSubmitted`: a draft with blank `ingredients_text.id` gives 422 `SPEC_INCOMPLETE` whose message names it; an item with a GTIN of 14 digits names `gtin`; a Domestic spec on an item with no BPOM number names `bpom_md`.
  - `makerCannotApproveOwnSubmission`: after a complete submit (status `IN_REVIEW`), `maker`'s approve is refused (4xx); `checker`'s approve makes it `ACTIVE`, and `GET /specs/{id}` shows `currentVersionNo` 1 and `currentStatus` `ACTIVE`.
  - `secondVersionSupersedesTheFirst`: version 2 approved: version 1 is `SUPERSEDED`, exactly one `ACTIVE` row in the table.
  - `approveRequiresInReview`: approving a `DRAFT` is 409.
  - `rejectNeedsANoteAndReturnsToDraft`: a blank note is refused; a real note gives `DRAFT` with `decisionNote`.
  - `discardAndRetire`: discarding a draft removes it; retiring the `ACTIVE` version gives `RETIRED` and `currentVersionNo` null.
  - `listFiltersByBrandFlavorAndMarket`: two specs, filters return the right one with `sizeCode` from the content.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=SpecLifecycleIT`. Expected: FAIL (404 on every path).
- [ ] **Step 3: Implement** the four classes.
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=SpecLifecycleIT,StandaloneArchitectureTest`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging: spec lifecycle with approval"`.

### Task 4: Plant print profiles

**Files:**
- Create in `fms-backend/src/main/java/com/pms/packaging/`: `PlantProfileService.java`, `PlantProfileApprovalHandler.java`, `PlantProfileController.java`, `PlantProfileDtos.java`
- Test: `fms-backend/src/test/java/com/pms/packaging/PlantProfileIT.java`

**Interfaces (Produces, REST):**
- `GET /plant-profiles?factoryId=` (`PACKAGING_VIEW`) → `PlantProfile[]` = `{ id, factoryId, plantCode, versionNo, status, sample, companyName, addressLines[], halalCertId, sharedLineAllergens{id,en}, effectiveFrom, createdBy, submittedBy, approvedBy, decidedAt, decisionNote }`.
- `GET /plant-profiles/{id}`; `POST /plant-profiles` (`PACKAGING_MANAGE`, 201) body `{ factoryId, plantCode, companyName, addressLines, halalCertId?, sharedLineAllergens, effectiveFrom, sample? }` (new draft; `versionNo` = highest for the factory + 1); `PUT /plant-profiles/{id}` (draft, creator only); `POST /plant-profiles/{id}/submit`, `/approve`, `/reject`, `/retire` as for specs. Document type `PLANT_PRINT_PROFILE`; the approval command carries the profile's `factoryId`.
- Rules: `factoryId` must exist (`FactoryDirectory.find`, else 404); `plantCode` matches `^[A-Z]{2,8}$` and is upper-cased; a submit needs a non-blank `companyName`, at least one non-blank address line, and `sharedLineAllergens` with both languages (`SPEC_INCOMPLETE`); approving when another factory's `ACTIVE` profile already uses the code is a 409 `PLANT_CODE_IN_USE`; approving makes it `ACTIVE` and supersedes the factory's previous `ACTIVE` profile; audit actions `PLANT_PROFILE_CREATED`, `_UPDATED`, `_SUBMITTED`, `_APPROVED`, `_REJECTED`, `_RETIRED`.
- Read access to profiles is `PACKAGING_VIEW`; a factory-scoped viewer sees only profiles of factories in scope (`ScopeGuard.can`); management and approval are organization-wide.

- [ ] **Step 1: Write the failing IT** `PlantProfileIT`:
  - `lifecycleActivatesAndSupersedes`: create, submit, `checker` approves: `ACTIVE`; a second version approved: the first is `SUPERSEDED`.
  - `makerCannotApproveOwnProfile`.
  - `plantCodeIsUniqueAmongActiveProfiles`: factory B's profile with factory A's code fails to approve with 409 `PLANT_CODE_IN_USE`; after A's profile is retired it succeeds.
  - `incompleteProfileCannotBeSubmitted`: blank address lines or one missing allergen language give `SPEC_INCOMPLETE`.
  - `unknownFactoryIs404`; `lowerCaseCodeIsStoredUpperCase`; `badCodeIs422` (`"T-1"`).
  - `viewerSeesOnlyFactoriesInScope`: a `VIEWER` scoped to factory A lists A's profiles, not B's; `viewer` cannot create (403).
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=PlantProfileIT`. Expected: FAIL.
- [ ] **Step 3: Implement** the four classes (reuse any small helper from Task 3 instead of copying; a shared `Lifecycle` helper is fine if two copies would be identical).
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=PlantProfileIT,SpecLifecycleIT,StandaloneArchitectureTest`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging: plant print profiles with approval"`.

### Task 5: Proof API

**Files:**
- Create in `fms-backend/src/main/java/com/pms/packaging/`: `ProofService.java`, `LotPlantResolver.java`, `ProofAssembler.java`, `ProofController.java`
- Create: `docs/domain/flatprint-proof.example.json` (the contract fixture)
- Test: `fms-backend/src/test/java/com/pms/packaging/ProofAssemblerTest.java`, `fms-backend/src/test/java/com/pms/packaging/ProofApiIT.java`

**Interfaces:**
- Consumes: Task 3 and 4 data; `ItemQuery.find` (`ItemInfo.gtin()`, `code`), `LotComplianceLookup.forItem`, `FactoryDirectory.find` (`timezone`), `InventoryTraceQuery.findLotHeader` and `findLotStockLocations`, `LotLineagePort.upstream`, `ReceiptLineagePort.receiptLinesOf`, `ScopeGuard.current().factoryIds("PACKAGING_VIEW")`, `ScopeGuard.can`.
- Produces: `GET /api/v1/packaging/specs/{id}/versions/{no}/proof?factoryId=&lotId=` (`PACKAGING_VIEW`) → the payload described in Global Constraints. In pieces:
  ```java
  // ProofAssembler (pure)
  record Inputs(String specStatus, boolean sample, String market, JsonNode content, ItemFacts item,
                ComplianceFacts compliance, PlantFacts plant, Live live, Instant generatedAt, UUID specId, int versionNo, UUID plantFactoryId) { }
  record ItemFacts(String gtin) { }   record ComplianceFacts(boolean halalRequired, String bpomRegNo) { }
  record PlantFacts(String plantCode, String companyName, List<String> addressLines, String halalCertId, JsonNode sharedLineAllergens) { }
  record Live(String kodeProduksi, String bestBefore) { }
  static ObjectNode assemble(Inputs in);                       // the payload; keys in the order of the web type
  static String bestBefore(Instant expiresAt, ZoneId zone);     // "21 JUN 2027", English, upper case; "" when null
  static String contentHash(ObjectNode payload);                // sha256 hex of the payload without proof_meta, keys sorted
  // LotPlantResolver
  UUID resolve(UUID lotId, UUID requestedFactoryId, Set<UUID> visible);  // see rules
  ```
- Rules:
  - **Plant:** with `lotId`, the plant is the factory of the work order that produced the lot (`upstream`), else the factory of the receipt (`receiptLinesOf`), else the single factory where the lot has stock. If these give more than one distinct factory at the same step, or none, it is `LOT_PLANT_UNKNOWN` (422). A given `factoryId` that differs from the derived plant is `PLANT_FACTORY_MISMATCH` (422). Without `lotId`, `factoryId` is required and is the plant. The plant factory must be in the caller's `PACKAGING_VIEW` scope, else 404.
  - **Profile:** the plant factory's `ACTIVE` plant profile supplies layer 1 (`plant_code`, `name` = `companyName`, `address_lines`, `halal_cert_id`, `shared_line_allergens`); none gives `PLANT_PRINT_PROFILE_MISSING`. An optional `plantCode` query parameter that is not that profile's code gives `PLANT_CODE_MISMATCH`.
  - **Layers:** layers 2 and 3 are the content's; layer 4 is the content's with `regulatory.bpom_md` = the compliance BPOM number and `show_halal_front` = the compliance Halal flag; on a market other than `DOMESTIC_ID`, `bpom_md`, `sni_standard_back` and `bpom_qr_payload` are `null` whatever the content holds. Layer 5 with a lot: `kode_produksi` = lot number, `best_before` = `bestBefore(expiry, plant factory timezone)`; without a lot: the literal placeholders `"<LOT NO>"` and `"<BEST BEFORE>"`.
  - **Meta:** `proof_meta` = `{ spec_id, version_no, plant_factory_id, content_hash, generated_at }`.
  - A version in any status can be proofed; only `ACTIVE` gives `spec_status: "ACTIVE"`.
- `docs/domain/flatprint-proof.example.json` is one complete Domestic Loka proof (valid EAN-13, sample values) in the exact payload shape. P2b's web test and this task's IT both check against it.

- [ ] **Step 1: Write the failing tests:**
  - `ProofAssemblerTest`: `assembleOrdersKeysLikeTheWebType` (the top-level key list equals `spec_status, sample, brand, layout_family, flavor_code, market, gtin, 1_plant, 2_flavor_recipe, 3_pack_size, 4_market_region, 5_live_overprint, proof_meta`); `domesticCarriesComplianceValues` (`bpom_md` from compliance, `show_halal_front` true when halal required); `exportNullsDomesticValuesEvenWhenContentHasThem` (content with all of `sni_standard_back` and `bpom_qr_payload` set, market `EXPORT_SG`: all three null); `draftAndSampleFlags` (a `SUPERSEDED` status gives `"DRAFT"`); `bestBeforeFormat` (`2027-06-21T10:00:00Z` in `Asia/Jakarta` gives `"21 JUN 2027"`; a date near midnight rolls with the zone; null gives `""`); `contentHashIgnoresMetaAndKeyOrder`; `shapeMatchesTheExampleFixture` (the example file's key paths, as a sorted list of dotted paths, equal those of an assembled payload).
  - `ProofApiIT` (fixture as in `SpecLifecycleIT` plus plant profiles, a lot, and the lot fixtures from `LotApiIT`): `proofWithoutALotUsesPlaceholders`; `proofWithALotStampsLotNumberAndBestBefore`; `exportProofHasNoDomesticValues` (stored content hand-inserted with `sni_standard_back` set); `activeVersionIsActiveAndDraftIsDraft`; `supersededVersionIsNotLabelledActive`; `lotProducedInBIsProofedForBEvenIfHeldInA` (work order fixture in B, stock in A); `receivedLotUsesTheReceivingFactory`; `ambiguousLotIsRejected` (stock in two factories, no lineage → `LOT_PLANT_UNKNOWN`); `requestedFactoryMustMatchTheDerivedPlant` → `PLANT_FACTORY_MISMATCH`; `missingPlantProfileIsRejected`; `wrongPlantCodeIsRejected`; `viewerOutsideTheFactoryGets404`; `responseKeysMatchTheExampleFixture`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ProofAssemblerTest,ProofApiIT`. Expected: FAIL.
- [ ] **Step 3: Implement** the classes and the fixture file.
- [ ] **Step 4: Run** the same command and `StandaloneArchitectureTest`. Expected: PASS.
- [ ] **Step 5: Commit** `"packaging: proof API and contract fixture"`.

### Task 6: Dev seed

**Files:**
- Create: `fms-backend/src/main/java/com/pms/devseed/PackagingDevSeed.java`
- Test: `fms-backend/src/test/java/com/pms/devseed/PackagingDevSeedIT.java`

**Interfaces:**
- `@Profile("dev-seed") @Component class PackagingDevSeed implements ApplicationRunner`, idempotent, JDBC only (no dependence on `packaging` classes; the dev-only exception to module boundaries is stated in its Javadoc). It is never active without the profile.
- Creates, if missing: 42 `FINISHED_GOOD` items (`item.item`: `code` like `VELO-CHEESE-25G`, `base_uom 'PCS'`, `is_lot_tracked true`, `is_manufactured true`, `shelf_life_days 180`, a valid sample EAN-13 `gtin` unique per item, `status 'ACTIVE'`) for Velo (4 flavors × 25 g, 65 g, 160 g), Loka (5 × 30 g, 60 g, 180 g) and Teya (5 × 250 mL, 450 mL, 1.5 L), using the flavor codes of the plate manifest; per item, `compliance.item_compliance` (`halal_required true`) and `compliance.item_release_rule` (`bpom_reg_no 'BPOM RI MD 000000000000'`); and for each item two specs (`DOMESTIC_ID`, `EXPORT_SG`) each with one `ACTIVE` version 1, `sample true`, `effective_from` today, content in the shape of Task 2 (sample text, a six-row nutrition table, handling codes, Domestic `sni_standard_back` per brand: `SNI 4031:2018`, `SNI 01-4305-1996`, `SNI 3143:2025`, and a sample QR payload; Export languages `["en"]`, importer `"Sample Importer Pte Ltd, Singapore"`, `product_of "Product of Indonesia"`, both domestic values null). Mirror the sample text of `fms-web/src/features/flatprint/samples/samples.ts` (sizes, servings, serving sizes).
- For each existing factory whose `code` is one of `TNG`, `NGW`, `SMK`, `BJM`, `MKS`: one `ACTIVE` sample plant profile (`company_name "PT Surya Boga Nusantara"`, the sample address lines of the web samples, `halal_cert_id "SAMPLE-HALAL-<code>"`, `plant_code` = the code). Factories that do not exist are skipped with an info log; none are created.

- [ ] **Step 1: Write the failing IT** `PackagingDevSeedIT` (`@ActiveProfiles("dev-seed")` on top of `PostgresIT`; one factory with code `TNG` in the fixture):
  - `seedsFortyTwoItemsAndEightyFourActiveSampleSpecs`: counts; every version `ACTIVE` and `sample`; one spec per item and market.
  - `everySeededContentPassesTheRules`: read each `content` and run `SpecContentValidator.validateShape` and `missingForSubmit` (the test may use the package-private validator through a test class in package `com.pms.packaging`, or via the proof API; choose the proof API: for each spec, `GET .../proof?factoryId=<TNG factory>` as `SUPER_ADMIN` returns 200 and a payload whose Export variants have null `bpom_md`).
  - `seedsAPlantProfileOnlyForExistingFactories`: one profile for `TNG`; none for `NGW`.
  - `runningTwiceAddsNothing`: counts unchanged after a second `run`.
  - `doesNothingWithoutTheProfile`: a context without the profile has no `PackagingDevSeed` bean (check in a small separate test class without `@ActiveProfiles`).
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=PackagingDevSeedIT`. Expected: FAIL.
- [ ] **Step 3: Implement** the seed.
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=PackagingDevSeedIT,StandaloneArchitectureTest`. Expected: PASS. Document in `fms-backend/README.md` how to run with `SPRING_PROFILES_ACTIVE=dev-seed`.
- [ ] **Step 5: Commit** `"packaging: dev seed for sample specs"`.

### Task 7: Slice check
- [ ] **Step 1:** In `fms-backend`: `./mvnw -q test "-Dtest=!*IT"`, then `./mvnw -q test -Dtest=PackagingSchemaIT,SpecLifecycleIT,PlantProfileIT,ProofApiIT,PackagingDevSeedIT,StandaloneArchitectureTest,LotApiIT,ProcessApiIT`. Expected: all PASS.
- [ ] **Step 2:** In `fms-web`: `npm run build` (nothing changed there; confirms the contract file does not break anything). Expected: PASS.
- [ ] **Step 3:** Add the new document types to the web approvals filter later in P2b; note that here only.
- [ ] **Step 4:** Report to the user: the endpoint list, the contract fixture path, how to run the dev seed, and anything that needed a ruling.
