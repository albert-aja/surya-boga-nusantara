# Surya Boga Nusantara — Food Factory Management System (`about_project.md`)

> Last full scan: 2026-12-25 (`main` @ `fc18d8f`). Unmerged branch work is listed in Section 4 and is not counted in Sections 1-3.
> Structure rule: detailed project documentation & implemented features on top, half-built / active work in the middle, prioritized TODO list & recommendations at the bottom. When a task is completed, move it into Section 3 with a detailed explanation and remove it from Section 5.

---

## 1. Project Overview & Scope

**Surya Boga Nusantara (FMS)** is a standalone food-factory management system combining **TWMS** (temperature-controlled warehouse management), **PMS** (production management), **process control rules**, and **food-safety compliance** (BPOM CPPOB & Halal SJPH factory-side requirements).

### In Scope
End-to-end **factory-processed foods**:
- Procurement & incoming receiving with automated Halal and incoming QC quarantine gates.
- Formulation, baking/drying, thermal & process rule verification with immutable calculation traces.
- Dual-path packaging (purchased or crafted in-house) and packing (retail & bulk).
- Cold-chain warehouse management, $Q_{10}$-adjusted FEFO ranking, lot genealogy traceability, and recall blast-radius control.
- Factory operational costing (standard, actual, completeness gate, variances) — operational cost only.

### Out of Scope
Removed on 2026-12-17 in migration `V31__drop_dispatch_and_integration`:
- Retail / SMS store integration and inter-system outbox/inbox.
- E-commerce, customer dispatch, and shipments.
- Selling prices, commercial P&L, external accounting/GL, tax, and billing.
- Kitchen / commissary food operations.

### Product Brands (in `assets/products/`)
5 food/beverage brands present in asset folders:
- **Loka** — 5 flavors (`daun_jeruk`, `jagung` / `jagung_bakar`, `kerak_telor`, `original`, `rendang`).
- **Velo** — 4 flavors (`bbq`, `cheese`, `salt_pepper`, `seaweed`).
- **Teya** — 5 flavors (`apple_tea`, `honey_lemon`, `jasmine_tea`, `lychee_tea`, `unsweetened_jasmine_tea`).
- **Mooyo** — 10 variants (5 drinkable + 5 spoonable: blueberry, mango, matcha, plain/original, strawberry).
- **Benza** — 5 flavors (`cheese`, `crispy_bubble_crumb`, `fish`, `original`, `spicy`).

### Repository Layout
| Path | Description |
|---|---|
| `fms-backend/` | Java 21 / Spring Boot 4.1.1 modular monolith (package root `com.sbn`). 513 main Java files, 62 `@RestController` classes, 19 active DB schemas, Flyway `V1`–`V50`, 216 test files (94 `*IT` Testcontainers + 109 `*Test` unit/arch + 13 helpers). |
| `fms-web/` | React 19 / TypeScript 6 / Vite 8 / MUI 9 SPA (legacy package name `pms-web`). 64 lazy-loaded pages, 25 feature folders, 10 menu groups (42 entries, including `/station`), 98 Vitest files / about 500 test cases. |
| `fms-mobile/` | Flutter factory-floor mobile app (legacy package `pms_mobile`, UI title `TATA Production`, Dart SDK `^3.12.0`, Flutter `>=3.44.0`). 39 Dart files, 22 flat GoRouter routes, AES-256-GCM encrypted offline write queue (24 command types), 15 test files / 69 tests. |
| `docker-compose.yml` & `ops/` | 3-service local stack (`pms-postgres`, `pms-backend`, `pms-web`), backup/restore-drill scripts (`.sh`/`.ps1`), smoke tests, k6 load test, and Nginx rate-limit config. |
| `docs/` | Food domain specs (`docs/domain/`), specs and plans (`docs/superpowers/`), ops runbooks (`docs/runbooks/`), food backlog (`docs/recommendations.md`), pre-pivot history (`docs/architecture/`), obsolete `docs/feature-recommendations.md`. |
| `assets/` | Brand logos (`assets/logo/`) and product packaging/mockup imagery (`assets/products/`). |
| `.claude/` | Local agent git worktrees (see Section 4). |
| `.github/workflows/` | CI: backend tests and web test + build. |

---

## 2. Architecture, Tech Stack & Conventions

### Backend (`fms-backend/`)
- **Stack**: Java 21, Spring Boot 4.1.1, PostgreSQL 16 (`postgres:16-alpine`), HikariCP (max 20, 5s timeout), Flyway (`classpath:db/migration`, `V1`–`V50`), Springdoc OpenAPI 2.8.6 (`/v3/api-docs`, `/swagger-ui.html`), Lombok, ArchUnit 1.3.0, Testcontainers 1.20.4.
- **Persistence**: Hybrid JPA (`ddl-auto: validate`, `open-in-view: false`) for `org`, `iam`, `item`, `cost`, and parts of `inventory`/`procurement`, plus `JdbcTemplate` stores for `approval`, `bom`, `routing`, `wo`, `qc`, `compliance`, `packing`, `coldchain`, `engine`, and `trace`.
- **19 Active PostgreSQL Schemas** (after `V31` dropped `integ`): `org`, `iam`, `audit`, `platform`, `item`, `inv`, `proc`, `bom`, `rtg`, `wo`, `notif`, `qc`, `cost`, `approval`, `engine`, `compliance`, `pack`, `cold`, `packaging`.
- **Security & Auth**:
  - Stateless OAuth2 Resource Server (`SecurityConfig`, `@EnableMethodSecurity`) with multi-issuer JWT resolution (`JwtIssuerAuthenticationManagerResolver` + `JwksIssuerDecoderFactory`).
  - `IdentityJwtConverter`: token asserts identity only. Validates trusted issuer + `app_metadata.principal_type` in `[staff]`, then loads active local `iam.staff_profile` by `(identity_issuer, auth_subject)` (else `NotAPmsStaffException` → 401). Live grants & permissions load from DB on every request via `ScopeService` → `PmsPrincipal`.
  - **4-tier data scope hierarchy**: `ORG` → `LEGAL_ENTITY` → `FACTORY` → `WAREHOUSE`, enforced in service/query layers via `ScopeContext`, `ScopeGuard`, and `ScopedSpec`. Out-of-scope returns **404**; missing permission returns **403**.
  - CORS allows `PATCH` from the web origin.
  - `AdminBootstrap`: creates initial `SUPER_ADMIN` (`ORG` scope) when `PMS_BOOTSTRAP_ADMIN_ISSUER` and `PMS_BOOTSTRAP_ADMIN_SUBJECT` are set.
- **Cross-Cutting Platform Infrastructure** (`com.sbn.platform.*`):
  - `CorrelationIdFilter` (`X-Correlation-Id` echo + MDC logging).
  - `AppVersionFilter` (`X-App-Version` / `X-App-Platform` → HTTP `426 UPGRADE_REQUIRED`).
  - Durable `Idempotency-Key` support (`platform.idempotency_key`, `V30`).
  - `platform.document_counter` numbering, `platform.job_run_log` advisory-locked jobs, `LocalAttachmentStore` (`/var/lib/pms/attachments`), Actuator (`health`, `info`, `metrics` with liveness/readiness probes + `PmsOperationalHealthIndicator`).
  - ArchUnit enforcement (16 test files): per-module DB table ownership, pure engine boundary (`EngineBoundaryTest`), no dispatch/integration resurrection (`NoDispatchOrIntegrationTest`), profile activation strictly via approval (`ProfileActivationOnlyViaApprovalTest`), and standalone scope rules (`StandaloneArchitectureTest`).
- **Docker & Runtime**: Multi-stage `eclipse-temurin:21` Alpine build, non-root `pmsuser`, port `8081` (`PMS_SERVER_PORT`), graceful shutdown (`20s`). Default Postgres host port `5433`.

### Web (`fms-web/`)
- **Stack**: React `^19.2.8`, TypeScript `~6.0.2` (`es2023`, strict unused/module syntax flags), Vite `^8.2.2`, MUI `^9.4.0` + Emotion, React Router DOM `^7.18.3`, TanStack React Query `^5.102.8` (`retry: false`, `refetchOnWindowFocus: false`), Zustand `^5.0.15`, Axios `^1.20.0`, Supabase JS `^2.112.4`, React Hook Form `^7.87.0` + Zod `^4.5.4`, Notistack `^3.0.2`.
- **Auth & API Client**: `useSessionBootstrap()` reads `supabase.auth.getSession()` and subscribes to `onAuthStateChange`, calling `GET /api/v1/me` to hydrate `useAuthStore` (clears query cache on user switch/logout). Axios attaches `Authorization: Bearer <token>`; 401 signs out and clears store; other errors trigger snackbar toasts.
- **Routing & Layout**: 64 lazy-loaded pages with `<Suspense fallback={<PageSkeleton />}>`. `AppLayout` has a white brand top bar, an icon menu with folding groups (current group starts open), a "Find a page" box and a slide-in menu on narrow screens. Menu is filtered by `visibleNav(hasPermission, hasOrgWide)`. Unknown URLs redirect to Home.
- **Theming**: MUI light/dark theme, navy primary (`#0f2547` / `#9dbcf0`) and gold accent (`#e5a52d` / `#f2bd55`), thin borders instead of shadows, sentence-case buttons, persisted under `localStorage` key `"pms.theme"`. Green, amber and red mean status only and always carry a text label. Charts use MUI X Charts; barcodes and QR use `bwip-js`.
- **Deploy**: Multi-stage `node:22-alpine` → `nginx:alpine` SPA fallback (`try_files $uri $uri/ /index.html`), host port `5174`.

### Mobile (`fms-mobile/`)
- **Stack**: Flutter (`>=3.44.0`, Dart `^3.12.0`), `material_ui` (`1.2.0`), `flutter_riverpod` (`^3.5.0`), `go_router` (`^18.2.0`), `dio` (`^5.11.1`), `supabase_flutter` (`^2.18.5`), `mobile_scanner` (`^7.5.1`), `image_picker` (`^1.2.4`), `flutter_secure_storage` (`^11.2.0`), `cryptography` (`^2.9.0`), `connectivity_plus` (`^7.3.2`). Android (`com.pms.pms_mobile`, JVM 17) & iOS targets only.
- **State & Architecture**: Feature-first folders under `lib/features/*`. Riverpod manages auth, DI, API, and command queue; individual screens hold local state in `ConsumerStatefulWidget`. 22 flat GoRouter routes with auth redirect.
- **Offline Write Queue** (`lib/core/offline/`):
  - Write-only offline queue (reads require network; no SQLite/Drift read cache).
  - `CommandQueue`: assigns UUID v4 `commandId` sent as `Idempotency-Key`, states `pending` / `sending` / `done` / `rejected`, single-flight drain guard, retry backoff `[30s, 2m, 10m, 1h]` on retryable network/408/429/5xx errors, 4xx → `rejected`, 401 → preserves queue & pauses for re-login.
  - `EncryptedCommandStore`: persists `command_queue.enc` using **AES-256-GCM** with fresh 12-byte random nonce per write, atomic `.tmp` + rename, fail-closed `CorruptedQueueException` on tamper/wrong key, legacy plaintext JSON migration + zero-fill shredding, and full wipe + key deletion on explicit sign-out. Key stored in `FlutterSecureStorage` (`pms_mobile.command_queue.aes256_key`).
  - **24 wired command types**: `adjustment.create`, `wo.{start,complete,consume,scrap,output,defect}`, `downtime.{start,stop}`, `qc.{results,defect,attachment,complete}`, `receipt.{create,post}`, `putaway.{create,complete}`, `pallet.label`, `transfer.{create,post}`, `count.{lines,submit}`, `approval.{approve,reject}`.
- **Hardware & Runtime Config**: `--dart-define` keys (`SUPABASE_URL`, `SUPABASE_ANON_KEY`, `API_BASE_URL` defaulting to `http://10.0.2.2:8081`). Camera barcode/QR via `MobileScanner`; photos via `DevicePhotoPicker` (max 1920px, quality 82, 10 MB limit, JPEG/PNG/WebP magic-byte check, queued inline as base64).

### Localization Status (Target: English & Bahasa Indonesia)
Per `GEMINI.md`, the project targets bilingual **English & Bahasa Indonesia** with zero hardcoded UI strings in code.
- **Current status**: **0% localized** in both `fms-web` and `fms-mobile`.
  - `fms-web`: No i18n library, no locale JSON files; 100% hardcoded English across 64 pages and about 60 flag labels (`flagLabels.ts`). Locale formatting mixes `"en-US"`, browser default, ISO strings, and hardcoded `"IDR"`.
  - `fms-mobile`: No `l10n.yaml`, no `.arb` files, no `flutter_localizations`/`intl`; 100% hardcoded English.

---

## 3. Implemented Features (Detailed Reference)

### 3.1 Identity, Organization, RBAC, Scope & Ops Health
- **Backend** (`iam`, `org`, `platform.ops`, `V1`–`V2`):
  - Multi-tier org hierarchy: `Organization` → `LegalEntity` → `Factory` → `Warehouse` → `Bin`, plus `Workstation`.
  - 3 seeded system roles (`SUPER_ADMIN`, `FACTORY_MANAGER`, `VIEWER`) with scoped grants (`StaffScopeGrant`) and last-admin deactivation guard.
  - Endpoints: `/api/v1/me`, `/api/v1/roles`, `/api/v1/staff` (+ `grants`, `activate`, `deactivate`), `/api/v1/legal-entities`, `/api/v1/factories`, `/api/v1/warehouses`, `/api/v1/warehouses/{id}/bins`, `/api/v1/ops/health-summary`.
- **Web**: `LoginPage`, `HomePage` (dashboard, see 3.15), `FactoryListPage`, `FactoryDetailPage` (dialogs for legal entity, factory, warehouse, bins), `StaffListPage` (`StaffFormDialog`, `StaffGrantsDialog`), `RolesPage` (read-only permission chips), `OpsHealthPage` (DB status, Flyway version, attachment storage check, recent job runs).
- **Mobile**: `LoginScreen` (Supabase email/password + `/api/v1/me` staff validation), `HomeScreen` (permission-gated launcher cards + sign out with queue wipe).

### 3.2 Item Master, UoM & Per-Factory Configuration
- **Backend** (`item`, `V5`, `V20`):
  - `Item` master with GS1 GTIN-8/12/13/14 mod-10 validation, `ItemKind`, `CostGranularity`, lot/serial tracking policies, shelf-life settings, hierarchical `Category`, `Uom` & `UomConversion`, and per-factory `ItemFactory` overrides.
  - Endpoints: `/api/v1/items` (+ `activate`, `deactivate`, `factories`), `/api/v1/item-categories`, `/api/v1/uoms`, `/api/v1/uom-conversions`, `/api/v1/factories/{factoryId}/items/{itemId}`.
- **Web**: `ItemListPage`, `ItemDetailPage`, `SetupPage` (UoMs, conversions, category tree), with `ItemFormDialog` (client-side GTIN check via `src/lib/gtin.ts`), `ItemFactoryDialog`, `UomFormDialog`, `ConversionFormDialog`, `CategoryFormDialog`.

### 3.3 Warehouse & Inventory Core
- **Backend** (`inventory`, `V6`–`V7`, `V9`, `V14`, `V16`, `V27`–`V28`, `V43`):
  - Single-writer `InventoryPostingService` enforcing ledger/balance consistency across `inv.stock_ledger`, `inv.stock_balance`, `inv.lot`, `inv.serial_unit`, and `inv.reservation`.
  - Lot lifecycle via `LotStatusService` gated by `LotReleaseGuard` (5 compliance, QC and recall blockers, see 3.8).
  - **Holds stop use, not only release**: lots with open holds cannot be reserved or issued. Rework can still issue the held lot to its own rework order.
  - **Minimum shelf life for allocation**: process profile `ALLOCATION_SHELF_LIFE` (`minRemainingDays`) stops reservation of stock that expires too soon; with no profile, only expired stock is refused.
  - Stock adjustments with segregation-of-duties (SoD) approval via shared approval engine.
  - Internal warehouse transfers (`POST /api/v1/transfers/{id}/post|cancel`) and stock counts (`PUT /lines`, `submit/approve/reject/cancel`).
  - Pallets supporting configurable code strategy (`INTERNAL` vs GS1 `SSCC18` via `PMS_PALLET_CODE_STRATEGY`), content replacement, close/reopen, label payload generation + `label_print_log`, and putaway tasks.
  - Replenishment signals (`/api/v1/replenishment-signals`) plus advisory-locked `ExpiryJobService` and `ReorderJobService` (enabled only when `pms.jobs.enabled=true`).
  - Endpoints: `/api/v1/stock` (+ `ledger`, `reconcile`), `/api/v1/lots`, `/api/v1/serials`, `/api/v1/reservations`, `/api/v1/adjustments`, `/api/v1/transfers`, `/api/v1/stock-counts`, `/api/v1/pallets`, `/api/v1/putaway-tasks`, `/api/v1/replenishment-signals`, `/api/v1/reports/inventory(.csv)`.
- **Web**: `StockPage` (filters + ledger reconciliation), `LedgerPage`, `AdjustmentListPage`, `AdjustmentDetailPage`, `TransfersPage`, `StockCountsPage`, `PalletListPage`, `PalletDetailPage` (+ label dialog), `PutawayListPage`, `PutawayCreatePage`, `PutawayDetailPage`.
- **Mobile**: `StockLookupScreen` (scan/search serial → lot → item), `AdjustmentScreen` (draft adjustment queued offline), `PutawayScreen` (open tasks, create, text label display), `TransferScreen` (create/post offline), `StockCountScreen` (inline count lines & submit offline). *(See Section 4.7 for raw-ID UX limitations.)*

### 3.4 Procurement & Receiving
- **Backend** (`procurement`, `V8`, `V19`, `V37`, `V45`):
  - Suppliers, purchase orders (approved via shared approval engine), goods receipts (idempotent posting), and supplier returns (`submit/approve/reject/cancel/dispatch/close`).
  - **Automated receiving gates on GRN post** (`GoodsReceiptService`): runs `ReceivingComplianceGate` (Halal cert check) and `IncomingQcGate` (active incoming inspection plan). Any block or required QC forces the received lot into `QUARANTINE`, writes `compliance_flags` on `proc.goods_receipt_line`, and opens `compliance.lot_hold` on Halal blocks.
  - Endpoints: `/api/v1/suppliers`, `/api/v1/purchase-orders`, `/api/v1/goods-receipts` (+ `po-lines`, `post`, `cancel`), `/api/v1/supplier-returns`.
- **Web**: `SupplierListPage`, `PoListPage`, `PoDetailPage`, `ReceiptListPage`, `ReceiptFormPage`, `ReceiptDetailPage`, `SupplierReturnListPage`, `SupplierReturnDetailPage`.
- **Mobile**: `ReceiveScreen` (loads PO lines, queues `receipt.create` and `receipt.post` offline).

### 3.5 BOM, Routing, Production Planning & Scheduling
- **Backend** (`bom`, `routing`, `wo.ProductionPlanService`, `V10`–`V11`, `V23`):
  - Global versioned **BOMs** with diff compare and four-eyes approval (`BOM_VERSION` policy).
  - Global versioned **Routings** (`ROUTING_VERSION` policy) with `ideal_cycle_seconds` and per-factory workstation assignments.
  - **Production Plans**: readiness checks, confirmation, bulk WO generation, workstation schedule board, and WO rescheduling.
  - Endpoints: `/api/v1/boms` (+ `versions`, `diff`), `/api/v1/routings` (+ `workstations`, `assignments`), `/api/v1/production-plans` (+ `readiness`, `confirm`, `generate-work-orders`, `close`, `cancel`), `/api/v1/planning/schedule`, `/api/v1/planning/work-orders/{id}/reschedule`.
- **Web**: `BomListPage`, `BomDetailPage`, `BomEditorDialog`, `RoutingListPage`, `RoutingDetailPage`, `RoutingEditorDialog`, `AssignmentPanel`, `ProductionPlanListPage`, `ProductionPlanDetailPage`, `ScheduleBoardPage`.

### 3.6 Work Order Execution, Shifts, Downtime & Station Kiosk
- **Backend** (`wo`, `org.ShiftService`, `V12`–`V15`, `V39`):
  - WO lifecycle (`draft → released → in_progress / held → completed / cancelled`): release snapshots BOM/routing, pins the approved packaging spec (see 3.14) and creates FEFO material reservations (`inv.reservation`).
  - Semi-finished output is stocked as material, so the next order can reserve and issue it.
  - A repeat output that sends an existing lot back to quarantine writes an audit entry.
  - Idempotent execution endpoints: `start`, `issues`, `returns`, `consumptions`, `scraps`, `outputs` (auto-quarantines BPOM/QA items via `OutputReleaseGateService`, respects `serial_policy`), `defects`, `complete`, `movements` (virtual WIP), `genealogy`, `trace`. Expiry/quarantine override gated by `INV_EXPIRED_OVERRIDE`.
  - Food step-execution endpoints: `POST /api/v1/work-orders/{id}/batch-plan` (Baker's %), `POST .../operations/{seq}/weights`, `POST .../moisture-check`, `GET .../checks`.
  - Shifts, shift calendar, workstation-shift assignments, downtime categories & idempotent start/stop events, and station terminal snapshot (`GET /api/v1/workstations/{workstationId}/station`).
- **Web**: `WorkOrderListPage`, `WorkOrderDetailPage` (full lifecycle, reservations, execution dialogs, defects, movements, genealogy, trace dialog), `ShiftsPage`, `DowntimePage`, standalone kiosk `StationPage` (`/station`, online/offline guard, large-touch controls).
- **Mobile**: `WorkOrderLookupScreen` (search + barcode scan + status chips), `WorkOrderDetailScreen`, `WoConsumeScrapScreen`, `WoOutputScreen` (scanner + serials), `WoDefectScreen` (scanner), `DowntimeScreen`, `StationScreen` (56–60px glove-friendly buttons, active WO start/complete/output/scrap + downtime toggle).

### 3.7 Food-Safety Process Engine & Rules (`engine`, `process`)
- **Pure Engine Architecture** (`V32`–`V35`, `V46`):
  - `com.sbn.engine.core` + `com.sbn.engine.rules`: zero Spring/JPA/JDBC/module imports (enforced by `EngineBoundaryTest`).
  - Deterministic `Rule<I>.evaluate(input, params) → RuleResult(metrics, flags, steps)` with severities `INFO`, `WARN`, `BLOCK`. Time-series rules implement `TimeSeriesRule<I>`.
  - **Versioned Process Profiles** (`engine.process_profile`): JSONB params validated by `RuleParamCatalog` + `ProfileParamValidator` (`NET_WEIGHT` & `MAP_GAS` require `itemId`). Lifecycle `DRAFT → ACTIVE → RETIRED`; activation **only** via `PROCESS_PROFILE` approval policy (`ProfileActivationOnlyViaApprovalTest`). Lookup prefers item-specific active profile on date, falling back to factory default.
  - **Immutable Audit Trace** (`engine.calculation_trace`): `RuleRunner.run(...)` writes inputs, formula steps, metrics, flags, `profile_id`, `profile_version`, `device_time`, and `server_received_at`. PostgreSQL triggers (`trg_calc_trace_append_only`, `trg_calc_trace_no_truncate`) block `UPDATE`, `DELETE`, and `TRUNCATE` (verified by `CalculationTraceImmutabilityIT`).
  - **Catalog Endpoints**: `GET /api/v1/engine/profiles/rules` and `GET /api/v1/process/rules` serve typed input/param field metadata for catalog-driven UIs.
- **17 Wired Rules** *(`CHANGEOVER` exists as pure code only, see Section 4.4; `PACKAGING_MATCH` is on the unmerged P4 branch)*. Limits are compared on unrounded values; a process check item must match its subject.

| Rule Code | Domain | Key Metrics | Key Flags (`Severity`) | Wired Endpoint / Service |
|---|---|---|---|---|
| `HALAL_CERT_GATE` | Intake | `daysToExpiry` | `HALAL_CERT_MISSING` / `EXPIRED` (`BLOCK`), `EXPIRING_SOON` (`WARN`), `VALID` (`INFO`) | `ReceivingComplianceGateService` (GRN post) |
| `AQL_SAMPLING` | Intake | `defectPct` | `LOT_ACCEPTED` (`INFO`), `CONDITIONAL_USE_REWORK` (`WARN`), `LOT_REJECTED_RETURN` (`BLOCK`) | `POST /api/v1/qc/inspections/{id}/checks/aql` (+ `/engine/run/aql`) |
| `WATER_ACTIVITY` | Intake | `aw` | `SAFE_DRY_STORAGE` (`INFO`), `MOLD_RISK_HIGH` (`WARN`), `REQUIRES_REDRYING` (`BLOCK`) | `POST /api/v1/qc/inspections/{id}/checks/water-activity` |
| `BAKERS_PERCENT` | Formulation | `mass:*`, `totalMassKg`, `batchesNeeded`, `hydrationPct` | `MIXER_OVER_CAPACITY` (`BLOCK`), `HYDRATION_OUT_OF_SPEC` (`WARN`) | `POST /api/v1/work-orders/{id}/batch-plan` |
| `MOISTURE_CURVE` | Drying / Baking | `lossPct`, `ratePctPerHour`, `projectedMinutesToTarget` | `CASE_HARDENING_RISK` / `OVER_DRYING_YIELD_LOSS` (`WARN`), `TARGET_DRYNESS_HIT` (`INFO`) | `POST /api/v1/work-orders/{id}/operations/{seq}/moisture-check` |
| `NET_WEIGHT` | Packing | `sampleCount`, `meanG`, `minG`, `giveawayPerUnitG`, `t1SharePct`, `giveawayKg` | `UNDERWEIGHT_LEGAL_STOP` (`BLOCK`), `HIGH_GIVEAWAY_RECALIBRATE_FILLER` (`WARN`) | `POST /api/v1/packing/lots/{lotId}/checks/net-weight` + release blocker |
| `MAP_GAS` | Packing | `o2Pct`, `co2Pct` | `HIGH_RESIDUAL_OXYGEN` (`BLOCK`), `SEAL_LEAK_SUSPECTED` (`BLOCK`/`WARN`) | `POST /api/v1/packing/lots/{lotId}/checks/map` + release blocker |
| `Q10_SHELF_LIFE` | Cold Chain | `consumedHours`, `remainingHours` | `THERMAL_EXCURSION_MINOR` / `SHELF_LIFE_LOW` (`WARN`), `SHELF_LIFE_EXPIRED` (`BLOCK`) | `GET /api/v1/cold-chain/fefo`, `POST /api/v1/cold-chain/lots/{lotId}/assessment` |
| `PU_STERILITY` | Thermal | `pu` (trapezoid integration) | `KILL_STEP_VERIFIED` (`INFO`), `OVER_PROCESSED_QUALITY_LOSS` (`WARN`), `UNDER_PROCESSED_HOLD` (`BLOCK`) | `POST /api/v1/process/rule-checks` |
| `RAPID_COOLING` | Thermal | `stage1Minutes`, `stage2Minutes` | `DANGER_ZONE_BREACH_QUARANTINE` (`BLOCK`), `COOLING_ON_TRACK` (`INFO`) | `POST /api/v1/process/rule-checks` |
| `FREEZING_TIME` | Thermal | `estimatedHours` (Plank eq) | `SLOW_FREEZE_ICE_CRYSTAL_RISK` (`WARN`), `CORE_TEMP_NOT_REACHED` (`BLOCK`) | `POST /api/v1/process/rule-checks` |
| `FRYING_OIL` | Thermal | `tpmPct` (+ FFA / hrs / batches) | `OIL_DISCARD_MANDATORY` (`BLOCK`), `OIL_FILTER_NEEDED` (`WARN`) | `POST /api/v1/process/rule-checks` |
| `BRINE` | Formulation | `finalSaltPct` (+ nitrite ppm cap) | `UNDER_SALTED_SPOILAGE_RISK` (`BLOCK`), `NITRITE_LIMIT_EXCEEDED` (`BLOCK`) | `POST /api/v1/process/rule-checks` |
| `SEASONING_RATIO` | Formulation | `gPerKg` | `SEASONING_UNDER_APPLIED` / `OVER_APPLIED` / `CLUMPING_RISK` (`WARN`) | `POST /api/v1/process/rule-checks` |
| `PEARSON_STANDARDIZATION` | Formulation | `highKg`, `lowKg` | `OUT_OF_CORRECTION_RANGE` (`BLOCK`), `DOSING_ADJUSTED` (`INFO`) | `POST /api/v1/process/rule-checks` |
| `FERMENTATION` | Process | `elapsedHours`, `lastPh`, `lastBrix`, `lastTempC`, `brixDropRatePerHour` | `STAGE_*` / `HARVEST_WINDOW_OPEN` (`INFO`), `HARVEST_WINDOW_MISSED` / `TEMP_DRIFT_*` / `OVER_ACIDIFICATION_RISK` (`WARN`), `STUCK_FERMENTATION` / `CONTAMINATION_OR_ANOMALY` (`BLOCK`) | `POST /api/v1/process/rule-checks` |
| `CIP_VERIFY` | Sanitation | `failedChecks` | `CIP_VERIFIED` (`INFO`), `CIP_FAILED_RESANITIZE` (`BLOCK`) | `POST /api/v1/process/rule-checks` |

#### Rule Formulas
Taken from `com.sbn.engine.rules`. Limits such as $d_{soon}$ or $T_{ref}$ are process-profile parameters. Rounding is left out.

**Intake**

- `HALAL_CERT_GATE`, using the covering certificate with the latest end date (no certificate or none covering is `BLOCK`); `WARN` when $d \le d_{soon}$:

$$d = \text{validTo} - \text{onDate}$$

- `AQL_SAMPLING`, with $x$ defective units in a sample of $n$. Accept if $D \le D_{accept}$, conditional if $D \le D_{cond}$, else reject:

$$D = \frac{x}{n} \times 100$$

- `WATER_ACTIVITY` (moisture above its optional maximum also forces redrying):

$$\text{result} = \begin{cases} \text{safe} & a_w < a_{stable} \\ \text{mold risk} & a_{stable} \le a_w \le a_{mold} \\ \text{redry} & a_w > a_{mold} \end{cases}$$

**Formulation**

- `BAKERS_PERCENT`, with base mass $B$, line percent $p_i$ and mixer capacity $M_{max}$. `BLOCK` when $M > M_{max}$; `WARN` when hydration is outside $[h_{min}, h_{max}]$:

$$m_i = \frac{B\,p_i}{100} \qquad M = B + \sum_i m_i \qquad N_{batches} = \left\lceil \frac{M}{M_{max}} \right\rceil$$

- `BRINE`, with salt, water and product water masses. `BLOCK` when $S < S_{min}$ or nitrite ppm exceeds its maximum:

$$S = \frac{m_{salt}}{m_{water} + m_{product\,water} + m_{salt}} \times 100$$

- `SEASONING_RATIO`, under-applied when $r < r_{min}$, over-applied when $r > r_{max}$, clumping when $r > r_{clump}$:

$$r = \frac{1000\,m_{seasoning}}{m_{base}} \quad [\text{g/kg}]$$

- `PEARSON_STANDARDIZATION`, valid for $c_L \le c_T \le c_H$, batch mass $M$:

$$m_H = M\,\frac{c_T - c_L}{c_H - c_L} \qquad m_L = M - m_H$$

**Drying, thermal and cold chain**

- `MOISTURE_CURVE`, with first weight $W_0$ and last weight $W_n$. Case-hardening risk when $v > v_{max}$; over-dried when $L > L_{target} + \delta$; target hit when $L \ge L_{target}$. The projection $t_{left}$ applies only while $L < L_{target}$ and $v > 0$:

$$L = \frac{W_0 - W_n}{W_0} \times 100 \qquad v = \frac{100\,(W_{n-1} - W_n)}{W_0\,\Delta t_{hours}} \qquad t_{left} = 60\,\frac{L_{target} - L}{v} \ \text{min}$$

- `PU_STERILITY` (PU / F0), trapezoid rule with $\Delta t_i$ in minutes. Verified when $PU \ge PU_{target}$:

$$PU = \sum_{i} \frac{10^{(T_i - T_{ref})/z} + 10^{(T_{i+1} - T_{ref})/z}}{2}\,\Delta t_i$$

- `RAPID_COOLING`, timed from the last reading of the first hot run ($T \ge T_{hot}$). Breach if either stage runs over, including a stage still open:

$$t(T_{hot} \to T_{mid}) \le t_{1,max} \qquad t(T_{mid} \to T_{cold}) \le t_{2,max}$$

- `FREEZING_TIME` (Plank, slab of thickness $a$, shape factors $P$, $R$, result in seconds, reported in hours). Slow freeze when actual time exceeds $f_{slow}\,t$:

$$t = \frac{\rho\,L}{T_f - T_a}\left(\frac{P\,a}{h} + \frac{R\,a^2}{k}\right)$$

- `FRYING_OIL`, discard when $TPM \ge TPM_{discard}$ or $FFA \ge FFA_{discard}$; otherwise filter when either reaches its filter limit, or hours or batches reach their optional maximum.

- `Q10_SHELF_LIFE`, with $\Delta t_i$ in hours and $T_i$ the temperature at the start of the interval. Expired when $R \le 0$, low when $R < R_{low}$:

$$C = \sum_{i} \Delta t_i \, Q_{10}^{(T_i - T_{ref})/10} \qquad R = R_0 - C$$

**Packing**

- `NET_WEIGHT`, with label weight $W_L$, tolerance $MAV$, $n$ samples $w_i$ and $n_{T1}$ samples below $T_1$:

$$T_1 = W_L - MAV \qquad T_2 = W_L - 2\,MAV \qquad \bar{w} = \frac{1}{n}\sum_{i=1}^{n} w_i$$

$$\text{BLOCK if } \ \bar{w} < W_L \ \lor \ \min_i w_i < T_2 \ \lor \ \frac{100\,n_{T1}}{n} > s_{max}$$

$$g = \max(0,\ \bar{w} - W_L) \qquad G_{kg} = \frac{g \times N_{units}}{1000}$$

- `MAP_GAS`, `BLOCK` when $O_2 > O_{2,max}$ or the seal test fails; `WARN` when the seal test did not fail and $CO_2 \notin [CO_{2,min}, CO_{2,max}]$.

**Process and sanitation**

- `FERMENTATION`, with Brix $b$ at the last two readings. The stage is the first match of: active ($v_b \ge v_{active}$), conditioning ($pH \le pH_{target}$), lag (elapsed $\le t_{lag}$), else stuck:

$$v_b = \frac{b_{n-1} - b_n}{\Delta t_{hours}}$$

- `CIP_VERIFY`, counting failed checks over wash, rinse and sanitize. Every stage checks duration and flow; wash and sanitize also check temperature and concentration band. A missing stage counts as one failure; pass only when the count is 0.

### 3.8 Food-Safety Compliance, Packing & QA Release
- **Backend** (`compliance`, `packing`, `V36`–`V37`, `V40`–`V41`, `V48`–`V49`):
  - Halal certificate registry (`/api/v1/compliance/halal-certificates`, revoke), item compliance config (`/api/v1/compliance/items/{itemId}`), release rules (`/release-rules`), lot holds (`/lot-holds`).
  - **Two-person Halal override**: one person requests (reason of at least 10 characters), a different person approves. The lot page shows `AWAITING_SECOND_APPROVAL` in between (`V48`).
  - **BPOM check**: registration number, batch code (ReDoS-safe `SafeRegex`), expiry, and registration validity window (`bpomValidFrom` / `bpomValidUntil`) judged on the lot's **production date**, not release day (`V49`).
  - Automatic `QUARANTINE` on WO output when `bpomRequired || qaReleaseRequired` (`OutputReleaseGateService`).
  - Pack checks `NET_WEIGHT` and `MAP_GAS`, and QA release (`POST /api/v1/packing/lots/{lotId}/qa-release`): lot in `QUARANTINE`, item flagged for QA release, note of at least 10 characters, no open or failed inspection, latest pack checks not blocking, required checks present.
  - **Four-eyes QA release**: the person who recorded a pack check cannot release that lot. A release with no pack checks still needs only one person.
  - **5 blockers in `LotReleaseGuard`** on every transition to `AVAILABLE`:
    1. `LotHoldService` (open Halal hold).
    2. `BpomReleaseBlocker` (registration, batch code, validity, expiry).
    3. `PackCheckReleaseBlocker` (blocking or missing `NET_WEIGHT` / `MAP_GAS` check).
    4. `NcrHoldBlocker` (open NCR; its own in-progress rework order may still issue the lot).
    5. `RecallHoldBlocker` (lot is subject of, or un-cleared finding in, an open recall).

### 3.9 Cold-Chain & FEFO
- **Backend** (`coldchain`, `V42`):
  - Warehouse treated as temperature zone (`cold.zone_reading`).
  - `ThermalHistory` reconstructs piecewise temperature timeline from lot `firstStockInAt`.
  - `FefoRanker` ranks available lots by $Q_{10}$-adjusted effective remaining hours and flags `TELEMETRY_STALE`.
  - `POST /api/v1/cold-chain/lots/{lotId}/assessment` stores an immutable `CalculationTrace`.
  - Endpoints: `POST/GET /api/v1/cold-chain/warehouses/{warehouseId}/readings`, `GET /api/v1/cold-chain/fefo`, `POST /api/v1/cold-chain/lots/{lotId}/assessment`.

### 3.10 Quality Control, NCR, Rework, Traceability, Recall & Lot Hub
- **Backend** (`qc`, `trace`, `V18`–`V19`, `V38`, `V44`–`V45`):
  - Defect codes, versioned inspection plans, QC inspections (checklist results, defects, attachments upload/download), intake checks (`AQL_SAMPLING`, `WATER_ACTIVITY`) with `IntakeCheckGuard` preventing `PASSED` completion on blocking flags unless `QC_OVERRIDE` + `decisionNote` (`CONDITIONAL`).
  - NCR lifecycle (`submit/approve/reject/close/cancel`) and linked rework requests (`start/complete/cancel`). An NCR names the lot and its factory, and its hold cannot be lifted on its own.
  - **Traceability & Recall**: `LotGraphService` walks `FORWARD`, `BACKWARD`, and `BLAST_RADIUS` DAGs (upstream → roots → downstream siblings; depth 1–10, 500-lot cap, `truncated` flag). `RecallService.traceBlastRadius` creates `WAREHOUSE` and `WO` findings (refuses truncated graph unless `acceptTruncated=true`), mass quarantine, and finding clearance (`CLEARED`).
  - **Exact lineage**: trace links are marked *confirmed* (actual consumed to output lot) or *possible*, and each lot shows its pallets. Lots are shared across factories by design.
  - **Lot Detail Aggregator** (`LotDetailService`): `GET /api/v1/lots/{id}` and `GET /api/v1/lots/{id}/checks` merge header, BPOM/Halal flags, stock balances, producer WOs, open flags, all active holds (compliance, lot status, inspection, recall), and 1-hop traces.
- **Web** (incl. Food Screens Slices 1 & 2 merged on `main`):
  - Shared `FlagChips` + `RuleResultCard` components (`src/components/flags/`, 61 flag labels).
  - `LotListPage` (`/lots`, 50/page server paging, client status filter & expiry sort on current page) and `LotDetailPage` (`/lots/:id`, `TRACE_VIEW`) with `LotChecksTab`, `LotHoldsTab` (+ `OverrideHoldDialog`), and `LotTraceTab` (cycle-safe tree, depth-5 truncation banner).
  - `InspectionListPage`, `InspectionDetailPage`, `InspectionPlanListPage` (plans + defect codes tabs), `NcrListPage`, `NcrDetailPage`, `RecallListPage`, `RecallDetailPage`.
- **Mobile**: `QcInspectionListScreen` (search + scan + filters), `QcInspectionDetailScreen` (numeric/pass-fail/text checklist, defect logging, camera/gallery photo attachments queued offline as base64, completion gated by `QC_OVERRIDE`), `TraceScreen` (lot/serial/pallet scan & search linking to WOs).

### 3.11 Shared Approval Engine & Notifications
- **Backend** (`approval`, `notification`, `V17`, `V29`):
  - Configurable multi-step `ApprovalPolicy` (`APPROVAL_POLICY_MANAGE`) and `ApprovalConditionEvaluator`.
  - Shared engine governs **8 docTypes**: `BOM_VERSION`, `ROUTING_VERSION`, `PURCHASE_ORDER`, `STOCK_ADJUSTMENT`, `STOCK_COUNT`, `PROCESS_PROFILE`, `PACKAGING_SPEC`, `PLANT_PRINT_PROFILE`.
  - Event-driven in-app notifications listening to low stock, expiring/expired lots, WO holds, approval requests, and QC completions (`/api/v1/notifications`, `unread-count`, `read`, `read-all`).
- **Web**: `ApprovalsPage` (Inbox, All requests, Policies tabs; detail dialog w/ steps/decisions/history; idempotent approve/reject), `NotificationsPage` (unread filter, mark read/all).
- **Mobile**: `ApprovalsScreen` (inbox list, metrics, approve/reject queued offline with `via: 'MOBILE'`), `NotificationsScreen` (unread filter, mark read/all).

### 3.12 Factory Operational Costing & Reporting
- **Backend** (`cost`, `reports`, `V20`–`V21`, `V24`):
  - Operational costing only (no tax/GL/billing): `CostRate`, `OverheadPool` & `OverheadAllocationRule`, `StandardCostSeries`/`Revision` (manual or BOM/routing rollup), append-only `cost_ledger`, actual `ProductionCost` (provisional → completeness checklist/waive → immutable `FINAL`), post-finalization `CostAdjustment`, `ProductionVariance`, and `CostEffectivityJobService`.
  - Operational reports: inventory, production/WIP, OEE-lite (`OeeCalculator` with `INSUFFICIENT_DATA` guards to avoid misleading metrics), quality, and cost variance — all with CSV exports.
- **Web**: `CostRatesPage`, `OverheadPoolsPage`, `StandardCostListPage`, `StandardCostDetailPage`, `ProductionCostListPage`, `ProductionCostDetailPage`, `VarianceAnalyticsPage`, and 5-tab permission-gated `ReportsPage` (CSV download).

### 3.13 Operations, Runbooks & Verification Tooling
- **Ops scripts (`ops/`)**: `backup-postgres.{sh,ps1}` (custom `pg_dump` + SHA-256 + 35-day retention), `restore-drill.{sh,ps1}` (verifies SHA-256, restores temp DB, checks max Flyway version & zero ledger/balance mismatch, logs RTO seconds), `smoke-test.{sh,ps1}` (liveness/readiness, correlation ID, CORS preflight, optional health summary), `load-test-k6.js` (20→50→0 VUs over 3m, p95<500ms, p99<2s), `nginx-rate-limit.conf`.
- **Runbooks (`docs/runbooks/`)**: `01-backup-and-dr-drill.md`, `02-incident-response-and-security.md`, `03-pilot-cutover-and-hypercare.md`.
- **Test Suites**:
  - `fms-backend`: **216 Java test files**: 94 Testcontainers `*IT` (shared `postgres:16-alpine` container, full Flyway chain), 109 unit and ArchUnit tests, 13 helpers.
  - `fms-web`: **98 Vitest files, about 500 test cases** (unit, component and page tests with mocked APIs; no E2E suite yet).
  - `fms-mobile`: **15 Dart test files, 69 tests** (33 unit, 36 widget) covering API contracts, encrypted command queue, photo picker, auth, stock lookup, WO, trace, downtime, station, notifications, QC, warehouse, and approvals.


### 3.14 Flat Print Packaging (Phases 1-3)
Velo, Loka and Teya only. Spec: `docs/superpowers/specs/2026-12-19-flat-print-packaging-design.md`.
- **Renderer** (`fms-web/src/features/flatprint/`): optimized print plates with a manifest, layout files pinned to the coordinate maps, text slots, nutrition table, vector EAN-13 and QR, guides and print CSS. Test it in **Packaging layout lab** (`/packaging/lab`).
- **Packaging specs** (`packaging` module, `V47`): versioned spec per finished item with content rules, submit / approve / reject / retire, never approving your own submission. Proof API renders the pack for a plant and marks sample profiles.
- **Plant print profiles**: per-plant print data (e.g. plant code), with the same approval flow. Web pages `/packaging/specs`, `/packaging/specs/:id`, `/packaging/plant-profiles`, and a packaging section on the item page.
- **Spec pinning** (`V50`): releasing a conversion or packing work order pins the approved spec version and plant code, so later spec changes do not alter a running order. Printed packaging is a manufactured item.
- **Lot art**: each packaging lot records the art printed on it (from conversion, or typed for supplier-printed rolls). One lot keeps one art. Shown on work order and lot pages.
- Permissions: `PACKAGING_VIEW`, `PACKAGING_MANAGE`, `PACKAGING_APPROVE`; recording lot art needs `QA_RELEASE`.

### 3.15 Home Dashboard & Web Shell (UI redesign parts 1-2)
Spec: `docs/superpowers/specs/2026-12-24-ui-redesign-design.md`.
- **Needs attention**: tiles for quarantined lots, lots expiring in 14 days, approvals waiting and open NCRs, plus a list of lots needing action (`GET /api/v1/reports/stock/lot-attention`).
- **Charts**: output against plan (`/reports/output-plan`, by unit), OEE by line, downtime by cause (`/reports/downtime-causes`), cold room temperature. Each section is hidden without permission.
- **Shell**: see Section 2 (Web).

### 3.16 Continuous Integration
`.github/workflows` runs on pull requests and pushes to `main`: backend `mvnw test` (Docker available, so `*IT` run) and web `npm test` + `npm run build`. Web lint and mobile checks are not run.

---

## 4. Half-Built, Unwired & Actively In-Progress Work (as of 2026-12-25)

### 4.1 Unmerged branches
| Branch / worktree | State | Holds |
|---|---|---|
| `packaging-p4` (`C:/D/Project/sbn-packaging-p4`) | 6 commits ahead, 19 behind `main`, has uncommitted edits | Flat print P4: `PACKAGING_MATCH` rule, release blocker, `V51`, Pack & release tab on the lot page (net weight, MAP, match, QA release). |
| `worktree-p0-a-d` (`.claude/worktrees/p0-a-d`, locked) | 4 commits ahead, has uncommitted edits | P0 plans, `createdBy` on traces, roles as `NAMED` approvers, policies for 6 more document types. |
| `claude/trusting-davinci-e0a821` | 2 ahead, 84 behind | Web test helper `fill.ts` (paste instead of type, faster tests). |

Merged and safe to delete: `fix-known-gaps` and the 6 `food-pivot-*` branches. A detached worktree `C:/D/Project/sbn-ci` also exists.
The four `docs/superpowers/plans/2026-12-25-p0-*.md` files are untracked in the `main` checkout (committed on `worktree-p0-a-d`).

### 4.2 Flat print packaging
- P1-P3 merged (3.14). P4 in progress (4.1). **P5** (batch compliance dossier snapshot) not started.
- **Spec gap:** `packaging-coordinate-maps.md` maps Velo, Loka and Teya only; Mooyo and Benza have no maps.
- **Filename glitches:** `mooyo/drikable_matcha.jpeg` typo; `jagung` vs `jagung_bakar`; `spoonable_plain` vs `spoonable_original`.

### 4.3 Food screens (web): 2 of 7 slices done
Spec: `docs/superpowers/specs/2026-12-18-food-screens-web-design.md`.
- **Done:** flags and rule catalog (slice 1), lot hub (slice 2). Slice 5 (pack and release) is inside P4.
- **Unwired:** `fms-web/src/features/rules/RuleForm.tsx` renders any rule form from the backend catalog, but no page imports it.
- **Not started:** slice 3 (receiving intake checks and Halal banner), 4 (batch plan, step readings, station step rules), 6 (cold-chain and FEFO views), 7 (compliance and process profile screens). Until then, those backend features have no web UI.

### 4.4 Backend partly built
1. **`ChangeoverRule`**: pure rule, catalog entry and test exist; not registered or called. No Halal or allergen line changeover yet (plan P0-C).
2. **Calculation trace fields**: `createdBy` is `NULL` on `main` (fixed on `worktree-p0-a-d`); `costImpact` / `costCurrency` are never filled.
3. **Approvals**: `roleId` on `NAMED` steps is ignored on `main`, and `NCR`, `SUPPLIER_RETURN`, `COST_RATE`, `OVERHEAD_RULE`, standard cost and `COST_ADJUSTMENT` still approve outside the shared inbox (partly done on `worktree-p0-a-d`).
4. **`BLOCK` process flags** (`PU_STERILITY`, `RAPID_COOLING`, `CIP_VERIFY`, ...) are recorded but do not quarantine a lot or stop work order completion (plan P0-B).
5. **BOM `BACKFLUSH`** is accepted but never executed.
6. **`AUDIT_VIEW`** is seeded but has no API. No role create/edit API (fixed roles).
7. `/api/v1/engine/run/aql` overlaps the QC check endpoint; attachments are stored on local disk only; scheduled jobs are off unless `pms.jobs.enabled=true`; notifications are in-app only.

### 4.5 Found in this review
- **Dates are computed in UTC.** Before 07:00 WIB "today" is still yesterday: BPOM production date (`BpomMetadataCheck`), QA release profile date, allocation shelf life, cost date, and several web date defaults and home chart ranges (`toISOString`). No `Asia/Jakarta` setting exists in backend or web source.
- **Home tiles lose context.** "Quarantined lots" and "Expiring in 14 days" both open `/lots` with no filter, and the lot list filters status and sorts expiry on the current page of 50 only, so the counted lots may not be visible.
- **Raw UUID inputs** in `InspectionListPage`, `RecallListPage` and `RecallDetailPage`.
- **No error boundary** in the web app, and unknown URLs silently redirect to Home.

### 4.6 Web minor gaps
- 0% i18n.
- Unused API methods: `costApi` (`effectiveRate`, `rateHistory`, `overheadRuleHistory`, `effectiveStandard`, `updateStandard`), `inventoryApi` (`transfer`, `cancelStockCount`), `planningApi.updatePlan`, `qcApi.cancelRework`.
- Notification badge loads once in `useEffect`, so it goes stale.
- `ShiftsPage.tsx` hardcodes `"2026-12-12"` as default date.
- Transfer create dialog allows one line only.

### 4.7 Mobile (`fms-mobile`) Gaps & Bugs
- **0% Food-Pivot Screens** — No lot hub, Halal/BPOM compliance, AQL/$a_w$ intake checks, process rules, pack checks, QA release, or cold-chain/FEFO screens.
- **0% Localization** — No `l10n.yaml`, no `.arb` files, no `intl` / `flutter_localizations`.
- **Raw-ID Warehouse UX** — `ReceiveScreen`, `PutawayScreen`, `TransferScreen`, and `StockCountScreen` are wired and tested but require raw ID text entry (no pickers or barcode scanner). `TransferScreen` hardcodes `inventoryClass: 'RAW'`. `PutawayScreen` displays text-only pallet label payload (no thermal printer).
- **Known bugs / gaps**:
  - `QueueScreen._editAndResend` allocates an unused `jsonCtrl` and only reads/writes top-level keys (`qtyDelta`, `countedQty`, `reason`, `note`), missing nested `body` / `lines` payloads (including `adjustment.create`).
  - `PmsApi.submitStockCount` omits `Idempotency-Key` header despite running through `CommandQueue`.
  - `AuthController.build()` never checks existing Supabase session on cold start (always boots signed out).
  - Several screens (`Approvals`, `Notifications`, `Downtime`, `Station`, `Receive`, `Putaway`, `Transfer`, `StockCount`) display 401 errors as strings instead of calling `onUnauthorized()`.
  - `PmsApp` connectivity stream subscription is never cancelled in `dispose()`.
  - `PmsApi.unreadNotificationCount()` and `approvalDetail()` are implemented/faked but unused in UI; notifications don't deep-link.
  - `StationScreen` operates only on `workOrders.first` and scraps `requirements.first`.
  - Scanner lacks torch, camera flip, and reticle overlay.
  - Legacy `TATA Production` / `pms_mobile` branding and Android debug signing for release builds.

### 4.8 Stale docs and legacy naming
- `docs/feature-recommendations.md` is pre-pivot (SMS + PMS) and obsolete, yet `navigation.ts` still cites it.
- The three app `README.md` files are outdated.
- Legacy names: `pms-web`, `pms_mobile`, `TATA Production`, `PMS_*` env vars, `"pms.theme"`.

---

## 5. TODO List & Feature Recommendations
Done items live in Section 3. Order inside each group is the suggested order.

### 5.1 Priority 0: Food safety & correctness
- [ ] **Merge `packaging-p4`** first: three P0 plans wait on it.
- [ ] **Merge approval and trace work** from `worktree-p0-a-d`, then finish plan P0-D (six document types, web).
- [ ] **Factory time zone (new):** store UTC, but decide "today", production date and shift date in the factory zone (default `Asia/Jakarta`), in backend and web. Test at 00:30 WIB.
- [ ] **`BLOCK` flags hold lots and work orders** (plan `p0-b`).
- [ ] **Changeover and Halal / allergen segregation** (plan `p0-c`; its five decisions need confirmation first).
- [ ] **Giveaway cost on `NET_WEIGHT` traces** (plan `p0-a`, task 2).
- [ ] **Second person for releases with no pack checks (new):** today one person can release.

### 5.2 Priority 1: Finish half-built work
- [ ] Flat print P5 (dossier `PACKAGING_PROOF` snapshot).
- [ ] Food screens slices 3, 4, 6, 7, reusing `RuleForm` (add profile diff editor and "what-if" rule test bench).
- [ ] UI redesign part 3 (module charts: readings vs limits, rejects by cause, stock by days to expiry, load vs capacity, cost variance, genealogy diagram) and part 4 (mobile).
- [ ] Add Mooyo and Benza coordinate maps; fix asset file names.
- [ ] Cherry-pick the test helper, then remove merged branches and worktrees.

### 5.3 Priority 2: English & Bahasa Indonesia
- [ ] **Mobile:** `flutter_localizations`, `intl`, `l10n.yaml`, `app_en.arb`, `app_id.arb`; move every UI and error string; language toggle (default Indonesian).
- [ ] **Web:** i18n library, EN and ID files (flags, menu, errors, validation, rule explanations), locale date / number / IDR format, CI check for missing keys. Do this before building more screens, so new text is not hardcoded.

### 5.4 Priority 3: Compliance & audit
**New menu group "Compliance"** (holds the items below):
- [ ] **Expiry cockpit:** Halal certificates, BPOM registrations, supplier audits, calibration and pest-control contracts, with 90/60/30-day alerts.
- [ ] **Audit dossier:** PDF / ZIP per product and date range (receipts, certificates valid at use, traces, CCP checks, genealogy, deviations).
- [ ] **Mock recall drill:** timed trace saved as audit evidence.
- [ ] **CAPA workflow:** NCR, root cause, action, verification, close, with due dates.
- [ ] **HACCP plan:** hazards, CCPs, limits, monitoring, actions, linked to process rules.
- [ ] **Allergen matrix:** product by allergen from BOM; warn on undeclared allergen.
- [ ] **Calibration register:** flag readings from overdue or failed instruments.
- [ ] **Document control (new):** SOPs and forms with versions, approval and read-acknowledge.
- [ ] **Training records (new):** hygiene and Halal training per staff, with expiry; warn when an untrained person signs a CCP.
- [ ] **Customer complaints (new):** complaint by lot code, linked to trace, NCR and recall.
- [ ] Approved supplier scorecard and PO blocking.
- [ ] Sanitation / GMP checklists, metal detector log, environmental swabs.
- [ ] Electronic signatures and time-boxed auditor read-only role.
- [ ] Audit log API (`AUDIT_VIEW`), viewer and "History" tab.

### 5.5 Priority 4: Production & analytics
- [ ] Yield and loss per step, in kg and IDR.
- [ ] BOM backflush.
- [ ] **New page "Shift handover":** open work orders, holds, downtime, notes, acknowledge.
- [ ] Full OEE with downtime reason codes.
- [ ] Changeover sequence optimizer (after P0-C).
- [ ] Packaging material and label reconciliation (printed, used, destroyed).
- [ ] **New page "Cold rooms":** live zone temperature, excursions, door alarms, CSV / MQTT logger import.
- [ ] Rework and near-expiry workbench.
- [ ] Scale / checkweigher capture and ZPL labels with reprint log.
- [ ] Home: add running work orders, expiring certificates, yield.
- [ ] Trend and SPC charts (frying oil, fill weight, pH, Brix).
- [ ] Cost-per-kg waterfall.
- [ ] Email / WhatsApp digests.

### 5.6 Priority 5: UI/UX
**Web quick wins (new first)**
- [ ] Home tiles open a filtered lot list; put lot status and expiry filters in the server query and in the URL.
- [ ] Replace UUID text boxes with searchable pickers.
- [ ] Error boundary and a "page not found" screen.
- [ ] Shared empty state with the next action ("No recalls. Start a trace").
- [ ] Live notification badge (React Query).
- [ ] Today as default date on `ShiftsPage`.
- [ ] Multi-line transfers, edit plan, cancel count / rework, cost history (API methods already exist).

**Web larger**
- [ ] Global search `Ctrl+K`: lot, SSCC, work order, SKU, supplier.
- [ ] "Why was this blocked?" card: rule, value, limit, profile version, next step.
- [ ] Pinned and recent pages at the top of the menu (new).
- [ ] Saved filters, column pickers, bulk QA release.
- [ ] Genealogy graph with PDF export.
- [ ] Accessibility: follow system theme, contrast, focus order, keyboard use.

**Mobile**
- [ ] Fix bugs in 4.7 (session restore, 401 handling, queue edit, idempotency key, stream dispose).
- [ ] Redesign part 4: brand theme, large Scan button, job tiles, progress bars.
- [ ] Food flows: guided receiving, CCP check cards, lot hub, cold readings, QA release.
- [ ] Pickers and scanning instead of raw IDs; choose inventory class; choose work order on station.
- [ ] Torch, camera flip, reticle, sound and vibration feedback, 56px targets.
- [ ] Badge, deep links, approval detail.
- [ ] Tablet line display.
- [ ] Rebrand to `fms_mobile` and release signing.

### 5.7 Priority 6: Platform
- [ ] CI: add web lint, mobile analyze / test, Flyway migration-order check across branches.
- [ ] Rename `PMS_*` / `pms-*` to `FMS_*` / `fms-*` in one commit.
- [ ] S3 / Supabase attachment storage.
- [ ] Enable scheduled jobs; structured logs, metrics, alerts; generated TS and Dart API clients.
- [ ] End-to-end golden path test: receive, produce, QC, release, trace.
- [ ] Demo dataset with one story.
- [ ] Quarterly restore drill.
- [ ] Data retention policy per record type.
- [ ] Clean old docs and READMEs; fold `docs/recommendations.md` into this file.
