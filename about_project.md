# Surya Boga Nusantara — Food Factory Management System (`about_project.md`)

> Last full scan: 2026-12-19 (`main` @ `740c972`)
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
| `fms-backend/` | Java 21 / Spring Boot 4.1.1 modular monolith (package root `com.sbn`). 481 main Java files, 56 `@RestController` classes, 18 active DB schemas, Flyway `V1`–`V46`, 207 test files (88 `*IT` Testcontainers + 107 unit/arch + 12 helpers). |
| `fms-web/` | React 19 / TypeScript 6 / Vite 8 / MUI 9 SPA (legacy package name `pms-web`). 60 lazy-loaded pages across 23 feature modules, 10 sidebar groups (35 menu entries) + standalone `/station` kiosk, 74 Vitest files / 327 test cases. |
| `fms-mobile/` | Flutter factory-floor mobile app (legacy package `pms_mobile`, UI title `TATA Production`, Dart SDK `^3.12.0`, Flutter `>=3.44.0`). 39 Dart files, 22 flat GoRouter routes, AES-256-GCM encrypted offline write queue (24 command types), 15 test files / 69 tests. |
| `docker-compose.yml` & `ops/` | 3-service local stack (`pms-postgres`, `pms-backend`, `pms-web`), backup/restore-drill scripts (`.sh`/`.ps1`), smoke tests, k6 load test, Nginx rate-limit config, and RLS spike SQL. |
| `docs/` | Active food domain specs (`docs/domain/`), food-pivot & flat-print specs/plans (`docs/superpowers/`), ops runbooks (`docs/runbooks/`), untracked food backlog (`docs/recommendations.md`), historical pre-pivot furniture/SMS docs (`docs/architecture/`), and obsolete `docs/feature-recommendations.md`. |
| `assets/` | Brand logos (`assets/logo/`) and product packaging/mockup imagery (`assets/products/`). |
| `.claude/` | Contains an active parallel agent git worktree (`.claude/worktrees/trusting-davinci-e0a821`). |

---

## 2. Architecture, Tech Stack & Conventions

### Backend (`fms-backend/`)
- **Stack**: Java 21, Spring Boot 4.1.1, PostgreSQL 16 (`postgres:16-alpine`), HikariCP (max 20, 5s timeout), Flyway (`classpath:db/migration`, `V1`–`V46`), Springdoc OpenAPI 2.8.6 (`/v3/api-docs`, `/swagger-ui.html`), Lombok, ArchUnit 1.3.0, Testcontainers 1.20.4.
- **Persistence**: Hybrid JPA (`ddl-auto: validate`, `open-in-view: false`) for `org`, `iam`, `item`, `cost`, and parts of `inventory`/`procurement`, plus `JdbcTemplate` stores for `approval`, `bom`, `routing`, `wo`, `qc`, `compliance`, `packing`, `coldchain`, `engine`, and `trace`.
- **18 Active PostgreSQL Schemas** (after `V31` dropped `integ`): `org`, `iam`, `audit`, `platform`, `item`, `inv`, `proc`, `bom`, `rtg`, `wo`, `notif`, `qc`, `cost`, `approval`, `engine`, `compliance`, `pack`, `cold`.
- **Security & Auth**:
  - Stateless OAuth2 Resource Server (`SecurityConfig`, `@EnableMethodSecurity`) with multi-issuer JWT resolution (`JwtIssuerAuthenticationManagerResolver` + `JwksIssuerDecoderFactory`).
  - `IdentityJwtConverter`: token asserts identity only. Validates trusted issuer + `app_metadata.principal_type` in `[staff]`, then loads active local `iam.staff_profile` by `(identity_issuer, auth_subject)` (else `NotAPmsStaffException` → 401). Live grants & permissions load from DB on every request via `ScopeService` → `PmsPrincipal`.
  - **4-tier data scope hierarchy**: `ORG` → `LEGAL_ENTITY` → `FACTORY` → `WAREHOUSE`, enforced in service/query layers via `ScopeContext`, `ScopeGuard`, and `ScopedSpec`. Out-of-scope returns **404**; missing permission returns **403**.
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
- **Routing & Layout**: 60 lazy-loaded pages with `<Suspense fallback={<PageSkeleton />}>`. Protected layout (`AppLayout`) with permanent 240px left drawer filtered by `visibleNav(hasPermission, hasOrgWide)` across 10 groups / 35 entries, plus standalone kiosk `/station` outside `AppLayout`.
- **Theming**: MUI light/dark theme (`Inter`, 14px, primary indigo `#4f46e5`/`#818cf8`, secondary emerald `#059669`/`#34d399`), persisted via `useThemeStore` under `localStorage` key `"pms.theme"`.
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
  - `fms-web`: No i18n library, no locale JSON files; 100% hardcoded English across 60 pages and 61 flag labels (`flagLabels.ts`). Locale formatting mixes `"en-US"`, browser default, ISO strings, and hardcoded `"IDR"`.
  - `fms-mobile`: No `l10n.yaml`, no `.arb` files, no `flutter_localizations`/`intl`; 100% hardcoded English.

---

## 3. Implemented Features (Detailed Reference)

### 3.1 Identity, Organization, RBAC, Scope & Ops Health
- **Backend** (`iam`, `org`, `platform.ops`, `V1`–`V2`):
  - Multi-tier org hierarchy: `Organization` → `LegalEntity` → `Factory` → `Warehouse` → `Bin`, plus `Workstation`.
  - 3 seeded system roles (`SUPER_ADMIN`, `FACTORY_MANAGER`, `VIEWER`) with scoped grants (`StaffScopeGrant`) and last-admin deactivation guard.
  - Endpoints: `/api/v1/me`, `/api/v1/roles`, `/api/v1/staff` (+ `grants`, `activate`, `deactivate`), `/api/v1/legal-entities`, `/api/v1/factories`, `/api/v1/warehouses`, `/api/v1/warehouses/{id}/bins`, `/api/v1/ops/health-summary`.
- **Web**: `LoginPage`, `HomePage` (factory/warehouse counts + active scope grants), `FactoryListPage`, `FactoryDetailPage` (dialogs for legal entity, factory, warehouse, bins), `StaffListPage` (`StaffFormDialog`, `StaffGrantsDialog`), `RolesPage` (read-only permission chips), `OpsHealthPage` (DB status, Flyway version, attachment storage check, recent job runs).
- **Mobile**: `LoginScreen` (Supabase email/password + `/api/v1/me` staff validation), `HomeScreen` (permission-gated launcher cards + sign out with queue wipe).

### 3.2 Item Master, UoM & Per-Factory Configuration
- **Backend** (`item`, `V5`, `V20`):
  - `Item` master with GS1 GTIN-8/12/13/14 mod-10 validation, `ItemKind`, `CostGranularity`, lot/serial tracking policies, shelf-life settings, hierarchical `Category`, `Uom` & `UomConversion`, and per-factory `ItemFactory` overrides.
  - Endpoints: `/api/v1/items` (+ `activate`, `deactivate`, `factories`), `/api/v1/item-categories`, `/api/v1/uoms`, `/api/v1/uom-conversions`, `/api/v1/factories/{factoryId}/items/{itemId}`.
- **Web**: `ItemListPage`, `ItemDetailPage`, `SetupPage` (UoMs, conversions, category tree), with `ItemFormDialog` (client-side GTIN check via `src/lib/gtin.ts`), `ItemFactoryDialog`, `UomFormDialog`, `ConversionFormDialog`, `CategoryFormDialog`.

### 3.3 Warehouse & Inventory Core
- **Backend** (`inventory`, `V6`–`V7`, `V9`, `V14`, `V16`, `V27`–`V28`, `V43`):
  - Single-writer `InventoryPostingService` enforcing ledger/balance consistency across `inv.stock_ledger`, `inv.stock_balance`, `inv.lot`, `inv.serial_unit`, and `inv.reservation`.
  - Lot lifecycle via `LotStatusService` gated by `LotReleaseGuard` (4 compliance/QC/recall blockers).
  - Stock adjustments with segregation-of-duties (SoD) approval via shared approval engine.
  - Internal warehouse transfers (`POST /api/v1/transfers/{id}/post|cancel`) and stock counts (`PUT /lines`, `submit/approve/reject/cancel`).
  - Pallets supporting configurable code strategy (`INTERNAL` vs GS1 `SSCC18` via `PMS_PALLET_CODE_STRATEGY`), content replacement, close/reopen, label payload generation + `label_print_log`, and putaway tasks.
  - Replenishment signals (`/api/v1/replenishment-signals`) plus advisory-locked `ExpiryJobService` and `ReorderJobService` (enabled only when `pms.jobs.enabled=true`).
  - Endpoints: `/api/v1/stock` (+ `ledger`, `reconcile`), `/api/v1/lots`, `/api/v1/serials`, `/api/v1/reservations`, `/api/v1/adjustments`, `/api/v1/transfers`, `/api/v1/stock-counts`, `/api/v1/pallets`, `/api/v1/putaway-tasks`, `/api/v1/replenishment-signals`, `/api/v1/reports/inventory(.csv)`.
- **Web**: `StockPage` (filters + ledger reconciliation), `LedgerPage`, `AdjustmentListPage`, `AdjustmentDetailPage`, `TransfersPage`, `StockCountsPage`, `PalletListPage`, `PalletDetailPage` (+ label dialog), `PutawayListPage`, `PutawayCreatePage`, `PutawayDetailPage`.
- **Mobile**: `StockLookupScreen` (scan/search serial → lot → item), `AdjustmentScreen` (draft adjustment queued offline), `PutawayScreen` (open tasks, create, text label display), `TransferScreen` (create/post offline), `StockCountScreen` (inline count lines & submit offline). *(See Section 4.6 for raw-ID UX limitations.)*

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
  - WO lifecycle (`draft → released → in_progress / held → completed / cancelled`): release snapshots BOM/routing and creates FEFO material reservations (`inv.reservation`).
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
- **17 Wired Rules** *(18th rule `CHANGEOVER` exists as pure code only — see Section 4.4)*:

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
- **Backend** (`compliance`, `packing`, `V36`–`V37`, `V40`–`V41`):
  - Halal certificate registry (`/api/v1/compliance/halal-certificates`, revoke), item compliance config (`/api/v1/compliance/items/{itemId}`), release rules (`/release-rules`), lot holds (`/lot-holds`, audited `HALAL_OVERRIDE` with ≥10-char reason).
  - BPOM metadata check (`bpomRegNo`, ReDoS-safe `SafeRegex` batch-code validation, non-null `expiresAt`).
  - Automatic `QUARANTINE` on WO output when `bpomRequired || qaReleaseRequired` (`OutputReleaseGateService`).
  - Pack checks (`NET_WEIGHT`, `MAP_GAS`) and `QaReleaseService` (`POST /api/v1/packing/lots/{lotId}/qa-release`, requires `QUARANTINE` lot, ≥10-char note, no open/failed QC inspection, passing pack checks).
  - **4-Blocker `LotReleaseGuard`** enforced on every transition to `AVAILABLE`:
    1. `LotHoldService` (open Halal hold).
    2. `BpomReleaseBlocker` (registration number, batch code regex, expiry).
    3. `PackCheckReleaseBlocker` (blocking or missing active item-specific `NET_WEIGHT`/`MAP_GAS` check).
    4. `RecallHoldBlocker` (lot is subject or un-cleared finding of an open recall).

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
  - NCR lifecycle (`submit/approve/reject/close/cancel`) and linked rework requests (`start/complete/cancel`).
  - **Traceability & Recall**: `LotGraphService` walks `FORWARD`, `BACKWARD`, and `BLAST_RADIUS` DAGs (upstream → roots → downstream siblings; depth 1–10, 500-lot cap, `truncated` flag). `RecallService.traceBlastRadius` creates `WAREHOUSE` and `WO` findings (refuses truncated graph unless `acceptTruncated=true`), mass quarantine, and finding clearance (`CLEARED`).
  - **Lot Detail Aggregator** (`LotDetailService`): `GET /api/v1/lots/{id}` and `GET /api/v1/lots/{id}/checks` merge header, BPOM/Halal flags, stock balances, producer WOs, open flags, all active holds (compliance, lot status, inspection, recall), and 1-hop traces.
- **Web** (incl. Food Screens Slices 1 & 2 merged on `main`):
  - Shared `FlagChips` + `RuleResultCard` components (`src/components/flags/`, 61 flag labels).
  - `LotListPage` (`/lots`, 50/page server paging, client status filter & expiry sort on current page) and `LotDetailPage` (`/lots/:id`, `TRACE_VIEW`) with `LotChecksTab`, `LotHoldsTab` (+ `OverrideHoldDialog`), and `LotTraceTab` (cycle-safe tree, depth-5 truncation banner).
  - `InspectionListPage`, `InspectionDetailPage`, `InspectionPlanListPage` (plans + defect codes tabs), `NcrListPage`, `NcrDetailPage`, `RecallListPage`, `RecallDetailPage`.
- **Mobile**: `QcInspectionListScreen` (search + scan + filters), `QcInspectionDetailScreen` (numeric/pass-fail/text checklist, defect logging, camera/gallery photo attachments queued offline as base64, completion gated by `QC_OVERRIDE`), `TraceScreen` (lot/serial/pallet scan & search linking to WOs).

### 3.11 Shared Approval Engine & Notifications
- **Backend** (`approval`, `notification`, `V17`, `V29`):
  - Configurable multi-step `ApprovalPolicy` (`APPROVAL_POLICY_MANAGE`) and `ApprovalConditionEvaluator`.
  - Shared engine currently governs **6 docTypes**: `BOM_VERSION`, `ROUTING_VERSION`, `PURCHASE_ORDER`, `STOCK_ADJUSTMENT`, `STOCK_COUNT`, `PROCESS_PROFILE`.
  - Event-driven in-app notifications listening to low stock, expiring/expired lots, WO holds, approval requests, and QC completions (`/api/v1/notifications`, `unread-count`, `read`, `read-all`).
- **Web**: `ApprovalsPage` (Inbox, All requests, Policies tabs; detail dialog w/ steps/decisions/history; idempotent approve/reject), `NotificationsPage` (unread filter, mark read/all).
- **Mobile**: `ApprovalsScreen` (inbox list, metrics, approve/reject queued offline with `via: 'MOBILE'`), `NotificationsScreen` (unread filter, mark read/all).

### 3.12 Factory Operational Costing & Reporting
- **Backend** (`cost`, `reports`, `V20`–`V21`, `V24`):
  - Operational costing only (no tax/GL/billing): `CostRate`, `OverheadPool` & `OverheadAllocationRule`, `StandardCostSeries`/`Revision` (manual or BOM/routing rollup), append-only `cost_ledger`, actual `ProductionCost` (provisional → completeness checklist/waive → immutable `FINAL`), post-finalization `CostAdjustment`, `ProductionVariance`, and `CostEffectivityJobService`.
  - Operational reports: inventory, production/WIP, OEE-lite (`OeeCalculator` with `INSUFFICIENT_DATA` guards to avoid misleading metrics), quality, and cost variance — all with CSV exports.
- **Web**: `CostRatesPage`, `OverheadPoolsPage`, `StandardCostListPage`, `StandardCostDetailPage`, `ProductionCostListPage`, `ProductionCostDetailPage`, `VarianceAnalyticsPage`, and 5-tab permission-gated `ReportsPage` (CSV download).

### 3.13 Operations, Runbooks & Verification Tooling
- **Ops scripts (`ops/`)**: `backup-postgres.{sh,ps1}` (custom `pg_dump` + SHA-256 + 35-day retention), `restore-drill.{sh,ps1}` (verifies SHA-256, restores temp DB, checks max Flyway version & zero ledger/balance mismatch, logs RTO seconds), `smoke-test.{sh,ps1}` (liveness/readiness, correlation ID, CORS preflight, optional health summary), `load-test-k6.js` (20→50→0 VUs over 3m, p95<500ms, p99<2s), `nginx-rate-limit.conf`, `rls-spike/rls_spike.sql`.
- **Runbooks (`docs/runbooks/`)**: `01-backup-and-dr-drill.md`, `02-incident-response-and-security.md`, `03-pilot-cutover-and-hypercare.md`.
- **Test Suites**:
  - `fms-backend`: **207 Java test files** — 88 Testcontainers `*IT` (shared `postgres:16-alpine` container, full `V1`–`V46` Flyway), 107 unit/ArchUnit tests (all 18 rules, `RuleParamCoverageTest`, `RuleRunnerWithRealProfilesTest`, 16 architecture tests), 12 test helpers.
  - `fms-web`: **74 Vitest files, 327 test cases** across all core libs & 23 feature modules (unit/component/page w/ mocked APIs; no E2E suite yet).
  - `fms-mobile`: **15 Dart test files, 69 tests** (33 unit, 36 widget) covering API contracts, encrypted command queue, photo picker, auth, stock lookup, WO, trace, downtime, station, notifications, QC, warehouse, and approvals.

---

## 4. Half-Built, Unwired & Actively In-Progress Work (as of 2026-12-25)

### 4.0 Added since 19 December (not yet described in section 3)
- **Food-safety gaps closed:** open NCR, recall and Halal holds block release, reservation and issue; two-person QA release and Halal override; BPOM judged on production date; recall lineage marked confirmed or possible, with pallets; minimum shelf life for allocation. Package renamed to `com.sbn`; CI runs backend and web tests.
- **Flat print packaging, phases 1-3:** renderer and layouts, `packaging` module with approved specs and plant print profiles, web screens, spec pinning and lot art.
- **UI redesign, parts 1-2** (`docs/superpowers/specs/2026-12-24-ui-redesign-design.md`): brand theme, new menu, home dashboard with needs-attention counts and four charts. Remaining: module charts and mobile.

### 4.1 Food Screens (Web-First) — Paused at Slice 2 of 7
Spec: `docs/superpowers/specs/2026-12-18-food-screens-web-design.md`.
- **Done**: Slice 1 (flags + backend rule catalog + `RuleForm`) and Slice 2 (Lot Hub `/lots` & `/lots/:id`).
- **Unwired module**: `fms-web/src/features/rules/` (`RuleForm.tsx`, `useProcessRules`, `useProfileRules`, `humanize.ts`, `serverError.ts`, 12 tests) supports catalog-driven rendering for `NUMBER`, `INTEGER`, `TEXT`, `BOOLEAN`, `DATETIME`, `GROUP`, `LIST`, `PAIR_LIST`, **but zero routes or pages import it yet**.
- **Paused** (deferred until after Flat Print P5): Slice 3 (Receive intake checks & Halal banner), Slice 4 (Make batch plan, step readings, `WO_OPERATION` step rules & station mode), Slice 6 (Cold-chain readings & FEFO view), Slice 7 (Compliance & Process Profiles UI). Slice 5 (Pack & release) is folded into Flat Print P4.

### 4.2 Hybrid Flat Print Packaging — Phases 1-3 merged, 4 in progress
Spec: `docs/superpowers/specs/2026-12-19-flat-print-packaging-design.md` & `docs/domain/packaging-coordinate-maps.md`.
- **Merged:** P1 (renderer, plates, layouts), P2 (packaging specs and plant print profiles, backend and web), P3 (spec pinning on work orders, lot art).
- **In progress:** P4 (match gate before pack and release) on branch `packaging-p4`.
- **Not started:** P5 (batch compliance dossier snapshot).
- **Spec gap:** `packaging-coordinate-maps.md` maps Velo, Loka and Teya only; Mooyo and Benza have no maps.
- **Filename glitches:** `mooyo/drikable_matcha.jpeg` typo; `jagung` (flat-print) vs `jagung_bakar` (mock); `spoonable_plain` vs `spoonable_original`.

### 4.3 Active Parallel Agent Git Worktree
- Worktree `.claude/worktrees/trusting-davinci-e0a821` on branch `claude/trusting-davinci-e0a821` (`31b9826`).
- **2 commits unmerged into `main`** (`a402435`, `31b9826`) adding `fms-web/src/test/fill.ts` (shared click+paste helper to speed up 28 Vitest test files under React 19 dev builds).
- **12 commits behind `main`** (does not have Slice 2 lot page or flat-print docs).

### 4.4 Backend Partially-Built / Unwired Items
1. **`ChangeoverRule` (`CHANGEOVER` / Allergen Changeover)** — Pure rule, `RuleParamCatalog` entry, and unit test exist, **but it is not registered in `RuleRegistry` and not invoked by any controller, WO, or plan**. Halal/non-Halal line changeover is not implemented yet.
2. **`CalculationTrace.createdBy`, `costImpact`, `costCurrency`** — Columns exist and are written by `RuleRunner`, **but `createdBy` is never set (always `NULL`)** and all 8 callers pass `null, null` for cost impact/currency.
3. **`ApprovalServiceImpl` ignores `roleId` on `NAMED` step approvers** — `ApprovalPolicyService` validates and stores `roleId`, but eligibility/quorum logic checks `staffProfileId` only.
4. **Split approval architecture** — 6 docTypes use the shared `approval` engine; 6 others (`NCR`, `SUPPLIER_RETURN`, `COST_RATE`, `OVERHEAD_RULE`, `STANDARD_COST`, `COST_ADJUSTMENT`) still use legacy direct approve/reject methods bypassing unified `/api/v1/approvals/inbox`.
5. **BOM `BACKFLUSH` unimplemented** — Accepted by `BomService` on BOM lines, but `WorkOrderExecutionService` has no backflush logic.
6. **`AUDIT_VIEW` permission has no API** — Seeded in `V2`, granted to `SUPER_ADMIN`, zero references in Java source. `iam` also lacks role CRUD (3 fixed roles).
7. **Other gaps**: `EngineController` exposes `/api/v1/engine/run/aql` (legacy overlap with `/qc/inspections/{id}/checks/aql`); `LocalAttachmentStore` is filesystem-only (no S3/Supabase Storage); scheduled jobs disabled by default (`pms.jobs.enabled` unset); notifications are in-app only.

### 4.5 Frontend (`fms-web`) Minor Gaps
- **0% i18n** (hardcoded English).
- **Unused `api.ts` methods**: `costApi` (`effectiveRate`, `rateHistory`, `overheadRuleHistory`, `effectiveStandard`, `updateStandard`), `inventoryApi` (`transfer`, `cancelStockCount`), `planningApi` (`updatePlan`), `qcApi` (`cancelRework`).
- `AppLayout` fetches notification unread count once in `useEffect` (`.catch(() => {})`) instead of React Query — badge stays stale after marking read.
- `ShiftsPage.tsx` hardcodes `"2026-12-12"` default dates for `calDate` and `effectiveFrom`.
- `TransfersPage` create dialog only supports 1 line item per transfer.

### 4.6 Mobile (`fms-mobile`) Gaps & Bugs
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

### 4.7 Stale Docs, Untracked Files & Legacy Naming
- `docs/feature-recommendations.md` is an **obsolete pre-pivot SMS+PMS document** (not applicable to food-only FMS).
- `fms-backend/README.md`, `fms-web/README.md`, and `fms-mobile/README.md` are severely outdated.
- Legacy naming remains: `pms-web`, `pms_mobile`, `PMS_*` env vars, `"pms.theme"`, `"pms-mobile"` alert text in `StationPage`.
- 6 already-merged local `food-pivot-*` git branches remain.

---

## 5. TODO List & Feature Recommendations

### 5.1 Priority 0 — Food-Safety & Correctness Fixes
- [x] **NCR hold blocker on QA release**: Ensure `QaReleaseService` / `LotReleaseGuard` blocks release when a lot has an open NCR.
- [x] **CORS `PATCH` fix**: Add `PATCH` to `SecurityConfig.corsConfigurationSource` so `PATCH /api/v1/cost/overhead-pools/{id}/active` works from browsers.
- [ ] **Wire `ChangeoverRule` & Halal line segregation**: Register `CHANGEOVER` in `RuleRegistry`, enforce allergen & Halal-to-non-Halal wash/changeover verification before WO start, and expose API/UI checks.
- [x] **Four-eyes QA release**: Require second-person sign-off for `BLOCK`-severity flags and rule-failure overrides (BPOM/SJPH separation of duties). _Done. A release with no pack checks still needs one person._
- [x] **Verify `subjectId` & `itemId` on process checks**: Validate ownership in `ProcessCheckService` and add optional auto-quarantine / WO-completion blocking for `BLOCK` flags (`PU_STERILITY`, `RAPID_COOLING`, `CIP_VERIFY`, etc.). _Ownership is checked; auto-quarantine on BLOCK flags was not added._
- [x] **BPOM check against lot production date**: Evaluate registration validity on the lot's production date rather than "today".
- [x] **Audit repeated WO output re-quarantine**: Write an explicit audit/status entry when repeat output into an existing lot re-quarantines it.
- [x] **Compare unrounded values**: Fix rounding-before-compare in `RapidCoolingRule` (minutes) and `FermentationRule` (rate).
- [ ] **Populate `CalculationTrace` audit/cost fields**: Set `createdBy` in `RuleRunner.run(...)` and pass `costImpact` / `costCurrency` where applicable.
- [ ] **FEFO-with-rules material reservations**: Upgrade WO reservations from plain expiry sorting to respect quarantine, Halal status, allergen segregation, and minimum remaining shelf-life. _Holds and minimum shelf life are enforced; allergen segregation is not._
- [x] **Exact lot-to-lot recall lineage & pallet layer**: Move recall tracing from per-WO ("everything in WO") to actual consumed→output lot links (distinguishing confirmed vs possible) and add pallet/SSCC nodes between lots and storage units.
- [x] **Per-factory lot metadata/status scoping**: Decide and enforce whether lot metadata/status is per-factory or global to prevent multi-factory leakage. _Decided: lots are shared across factories._
- [ ] **Approval engine consistency**: Support `roleId` in `ApprovalServiceImpl` for `NAMED` step approvers, and migrate the remaining 6 docTypes (`NCR`, `SUPPLIER_RETURN`, `COST_RATE`, `OVERHEAD_RULE`, `STANDARD_COST`, `COST_ADJUSTMENT`) onto the shared approval engine.

### 5.2 Priority 1 — Complete Active / Half-Built Work
- [ ] **Merge parallel agent test helper**: Rebase/cherry-pick `a402435` & `31b9826` (`fms-web/src/test/fill.ts`) from worktree `claude/trusting-davinci-e0a821` onto `main`, then clean up worktree & 6 merged `food-pivot-*` branches.
- [ ] **Clean up `assets/products/` & extend spec**: Fix `mooyo/drikable_matcha.jpeg` typo, align `jagung`/`jagung_bakar` & `spoonable_plain`/`spoonable_original` slugs, and add **Mooyo** and **Benza** to `docs/domain/packaging-coordinate-maps.md` & the flat-print spec. (`teya` renames & reorg committed in `c8a86ab` / `740c972`.)
- [ ] **Execute Flat Print Packaging Plans P1–P5**: Plate conversion script + `plates.manifest.json` + `fms-web/public/plates/`, `V47+` `packaging` module & `PLANT_PRINT_PROFILE`, `<FlatPrintPreview />` with `bwip-js` SVG barcodes/QR, spec pinning on conversion/packing WOs, `PACKAGING_MATCH` release blocker, and `dossier` `PACKAGING_PROOF` snapshot. _P1-P3 merged, P4 in progress._
- [ ] **Execute Food Screens (Web-First) Slices 3, 4, 6 & 7**: Build Receive intake checks/Halal banner (Slice 3), Make batch plan/step readings/`WO_OPERATION` step rules/station mode (Slice 4), Cold-chain readings & FEFO view (Slice 6), and Compliance & Process Profiles UI (Slice 7) — wiring `src/features/rules/RuleForm.tsx`, live profile diff/validation editor, and a "what-if" rule test bench.

### 5.3 Priority 2 — Bilingual Localization (English & Bahasa Indonesia)
- [ ] **Mobile (`fms-mobile`) EN/ID localization**: Add `flutter_localizations`, `intl`, `l10n.yaml`, `app_en.arb`, and `app_id.arb`; migrate 100% of hardcoded Dart UI & core error strings; add device language toggle (default Bahasa Indonesia).
- [ ] **Web (`fms-web`) EN/ID localization**: Install i18n library, build EN & ID dictionaries (including all 61 flag codes, nav, errors, validation, and plain-language rule explanations), standardize locale-aware date/number/IDR formatting, and add a CI script checking missing keys.

### 5.4 Priority 3 — Compliance & Audit Readiness
- [ ] **CPPOB / SJPH audit dossier generator**: One-click PDF/ZIP export per product + date range combining receiving records, active Halal certs at time of use, `CalculationTrace` logs, CCP checks, lot genealogy, and closed deviations.
- [ ] **Certificate & registration expiry cockpit**: Unified screen for Halal certs, BPOM registrations, supplier audits, calibration certs, and pest-control contracts with 90/60/30-day alerts.
- [ ] **Mock recall drill mode**: Timed forward/backward trace drill saved as annual BPOM/customer audit evidence (target 100% trace in <2–4h).
- [ ] **Full Deviation / CAPA workflow**: NCR → root cause → corrective action → verification → close with due dates and escalation.
- [ ] **HACCP plan model**: Hazard analysis → CCPs → critical limits → monitoring → corrective action linked directly to process rules.
- [ ] **Allergen matrix & label cross-check**: Auto-derive product × allergen matrix from BOM and warn when recipe changes introduce undeclared allergens.
- [ ] **Approved supplier scorecard & PO gating**: Track incoming QC reject rate, on-time rate, and cert expiry; block POs to unapproved/expired suppliers.
- [ ] **Calibration register**: Track thermometers, scales, and pH probes; flag readings captured after a failed/overdue calibration.
- [ ] **Sanitation / GMP checklists**: Mobile-first pre-op inspection, line clearance, pest-control, and hygiene logs with photo evidence.
- [ ] **Foreign-body / metal detector log**: Start/hourly/end test-piece logs, reject counts per lot, auto-hold on failure.
- [ ] **Environmental monitoring**: Swab sites, results, trends, and escalation for chilled/ready-to-eat lines.
- [ ] **Electronic signatures & Auditor read-only role**: Re-authenticated tamper-evident signatures ("reviewed", "approved", "released") plus time-boxed read-only access for BPOM/Halal auditors.
- [ ] **Audit log API & viewer**: Expose `AUDIT_VIEW` REST endpoints reading `audit.audit_log` and build a web "History" tab / Audit Log viewer on every document.

### 5.5 Priority 4 — Production, Operations & Analytics
- [ ] **Yield & loss tracking per step**: Compare theoretical vs actual yield per stage (thaw, trim, cook, cool, pack) in kg and IDR.
- [ ] **BOM `BACKFLUSH` execution**: Implement automatic backflush consumption in `WorkOrderExecutionService`.
- [ ] **Full OEE & shift handover log**: Downtime reason codes feeding line Availability × Performance × Quality plus read-and-acknowledge shift handover notes.
- [ ] **Changeover sequence optimizer**: Suggest WO ordering minimizing allergen/Halal changeovers using `ChangeoverRule` data.
- [ ] **Packaging material & label reconciliation**: Track packaging BOM usage and printed vs used vs destroyed label counts.
- [ ] **Cold-chain alarms & IoT ingest**: Door-open alarms, defrost-cycle suppression, excursion duration impact, and MQTT/CSV data-logger ingest.
- [ ] **Controlled rework & near-expiry workbench**: Enforce rework formula rules, max %, allergen compatibility, rework parent genealogy, and near-expiry action suggestions.
- [ ] **Scale / checkweigher & ZPL label printing**: Direct weight capture (USB/serial/MQTT) and ZPL thermal templates for lot, SSCC pallet, and ingredient labels with reprint audit logs.
- [ ] **Plant Manager Home & QA Dashboards**: Role-based landing dashboards (running WOs, holds, open NCRs, expiring certs, cold-chain alarms, yield, BLOCK/WARN rates, first-pass yield). _Home dashboard built; running WOs, expiring certificates and yield are not on it._
- [ ] **Rule-check trend charts & SPC**: Frying oil TPM/FFA decay prediction, brine/fermentation curves, and X-bar/R control charts for fill weight, pH, and Brix.
- [ ] **Cost-per-kg waterfall**: Material → labor → overhead → loss breakdown with variance to standard.
- [ ] **Scheduled WhatsApp / email report digests**: Daily production, weekly QA, and certificate-expiry summaries.

### 5.6 Priority 5 — Web & Mobile UI/UX Improvements
**Web (`fms-web`)**
- [ ] **Global search (`Ctrl/Cmd+K`)**: Jump directly to lot numbers, SSCCs, WOs, SKUs, or suppliers.
- [ ] **Interactive genealogy graph**: Expandable forward/backward tree highlighting holds/recalls with PDF export.
- [ ] **"Why was this blocked?" explanations**: Plain-language flag cards showing rule, measured value, limit, profile version, and next action.
- [ ] **Saved filters, column pickers & bulk actions**: Per-user grid state and bulk QA release.
- [ ] **Reactive notification badge**: Replace one-shot `useEffect` in `AppLayout` with React Query.
- [ ] **Remove hardcoded dates in `ShiftsPage`**: Replace `"2026-12-12"` defaults with current date helpers.
- [ ] **Wire unused API methods**: Multi-line transfers, edit production plan, cancel stock count/rework, and cost rate/rule/standard histories.
- [ ] **Theme & accessibility pass**: `prefers-color-scheme` auto theme, high-contrast floor mode, WCAG ≥4.5:1 contrast, focus order, keyboard shortcuts, and non-color-only status indicators.

**Mobile (`fms-mobile`)**
- [ ] **Food-safety floor flows**: Guided receiving (arrival temp, Halal cert check, COA photo), guided CCP/process check cards with instant feedback, mobile lot hub, cold-chain readings, and QA release.
- [ ] **Fix critical mobile bugs**: Cold-start Supabase session restore in `AuthController`, consistent `onUnauthorized()` on 401 across all screens, fix `QueueScreen._editAndResend` for nested `body`/`lines` payloads (and remove unused `jsonCtrl`), add `Idempotency-Key` to `submitStockCount`, and cancel connectivity stream subscription in `PmsApp.dispose()`.
- [ ] **Upgrade Warehouse & Station UX**: Replace raw ID inputs with pickers + barcode scanning, remove hardcoded `inventoryClass: 'RAW'` in `TransferScreen`, support multi-WO / requirement selection on `StationScreen`.
- [ ] **Scanner & feedback polish**: Torch toggle, camera flip, scan reticle, haptic/audio success-duplicate-error feedback (shared glove-friendly ≥56px design rules).
- [ ] **Notifications & Approvals polish**: Unread count badge on Home bell, notification deep-linking to entity screens, approval detail view (`approvalDetail()`), and docType filter.
- [ ] **Tablet line-display mode**: Wall-mounted auto-refreshing WO status/target/hold display.
- [ ] **Rebrand & release signing**: Rename `TATA Production` / `pms_mobile` / `com.pms.pms_mobile` to Surya Boga Nusantara (`fms_mobile`) and configure proper release signing.

### 5.7 Priority 6 — Platform, Housekeeping & Engineering
- [ ] **CI/CD pipeline**: Run backend unit + Docker Testcontainers `*IT` + Flyway `V1`→latest check, web lint/build/test, and mobile `flutter analyze`/`flutter test` on every PR. _Backend tests and web test/build run; web lint and mobile do not._
- [ ] **Mechanical package/env rename**: `com.pms` → `com.sbn` is done; still rename `PMS_*` / `pms-*` / `"pms.theme"` → `FMS_*` / `fms-*` in one coordinated commit.
- [x] **Resolve `RlsSpikeIT`**: Either re-implement Postgres RLS spike against the real schema or delete the disabled test and `ops/rls-spike/rls_spike.sql` if `ScopeGuard` remains the sole isolation layer. _Deleted._
- [ ] **Cloud object storage for attachments**: Add S3 / Supabase Storage implementation of `AttachmentStore` alongside `LocalAttachmentStore`.
- [ ] **Jobs, timezone & observability**: Enable/configure scheduled jobs (`pms.jobs.enabled`), enforce UTC storage + Asia/Jakarta (WIB) display with per-factory shift boundaries, add structured logs/metrics/alerts, and add OpenAPI-generated TS & Dart API clients.
- [ ] **Seeded demo dataset**: Single cohesive story dataset (products, suppliers, batches, recall drill) for demos, training, and screenshot tests.
- [ ] **Quarterly backup & restore drill**: Schedule and log `ops/restore-drill.*` runs per `docs/runbooks/01-backup-and-dr-drill.md`.
- [ ] **Documentation cleanup**: Archive/remove obsolete pre-pivot `docs/feature-recommendations.md`, refresh outdated `fms-backend/README.md`, `fms-web/README.md`, and `fms-mobile/README.md`, and consolidate untracked `docs/recommendations.md` into this file.
