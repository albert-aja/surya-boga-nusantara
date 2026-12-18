# Food Screens Slice 1 — Flag Display and Rule Catalog Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship the base every later food screen stands on: a shared flag display, a backend rule catalog (profile param fields and rule input fields), and one web form drawn from that catalog.

**Architecture:** The backend turns what `ProfileParamValidator` hard-codes into a public `RuleParamCatalog` that the validator itself reads, so the catalog and the validator cannot drift. Rule input fields are read by reflection from the input record each process rule takes (`RuleRegistry.Binding.inputType()`). Two read endpoints serve them. The web gets a `FlagChips` component with a label table, and a `RuleForm` that renders any field list with react-hook-form.

**Tech Stack:** Java 21, Spring Boot, JUnit 5 + AssertJ + MockMvc + Testcontainers (`PostgresIT`); React 19, MUI 9, React Query 5, react-hook-form 7, vitest + Testing Library.

**Spec:** `docs/superpowers/specs/2026-12-18-food-screens-web-design.md` (slice 1 of 7). Later slices get their own plans.

## Global Constraints
- The backend decides pass/fail. The web never computes rule results or blocking.
- A flag code with no label shows the code itself. A new backend flag never breaks a screen.
- Writes send an `Idempotency-Key` header. Every permission is still enforced by the backend.
- ArchUnit (`StandaloneArchitectureTest`) stays green. `process` may depend on `engine`, not the reverse.
- No Flyway migration in this slice.
- Web: one folder per feature, tests beside the code, run with `npm test` in `fms-web`.
- Backend unit tests: `./mvnw -q test "-Dtest=!*IT"`. ITs need Docker. Run a single IT with `-Dtest=ProcessApiIT`. Check that no other Maven run is using `fms-backend/target` at the same time: a parallel build deletes class files mid-compile.

## Review Focus
1. **A rule input has an optional field** (BRINE `productWaterMassKg`, `nitritePpm`). The form must let it stay empty and send no key (not `null`, not `0`). Covered in Task 2 (catalog marks it optional) and Task 5 (form omits it).
2. **A repeating reading group with zero rows** (PU_STERILITY `readings` list). The form must refuse to submit an empty required list, rather than send `[]` and get a 422 the user can't read. Covered in Task 5.
3. **Decimal typed with a comma** (`1,5`, common in Indonesian locale). It must be refused at the field, not sent as NaN. Covered in Task 5.
4. **Server rejects a value** (`profile param 'q10' must not exceed 10`). The message must show on the `q10` field when the quoted key matches a field, else above the form. Covered in Task 5.
5. **Unknown or future flag code and unknown severity.** Show the code, neutral colour, no crash. Covered in Task 4.

---

### Task 1: `RuleParamCatalog` — one source for profile param fields

**Files:**
- Create: `fms-backend/src/main/java/com/pms/engine/profile/RuleParamCatalog.java`
- Modify: `fms-backend/src/main/java/com/pms/engine/profile/ProfileParamValidator.java`
- Test: `fms-backend/src/test/java/com/pms/engine/profile/RuleParamCatalogTest.java`

**Interfaces:**
- Produces (public, package `com.pms.engine.profile`):
  ```java
  public final class RuleParamCatalog {
      public enum FieldType { NUMBER, LIST }
      public enum Bound { NONE, POSITIVE, NON_NEGATIVE }
      public record ParamField(String key, FieldType type, boolean required, Bound bound,
                               BigDecimal max /* nullable */, boolean wholeNumber) { }
      public static Set<String> ruleCodes();                 // insertion order, unmodifiable
      public static List<ParamField> fields(String ruleCode); // throws IllegalArgumentException("Unknown rule code X")
      public static boolean requiresItem(String ruleCode);    // NET_WEIGHT, MAP_GAS
  }
  ```

- [ ] **Step 1: Write the failing tests** in `RuleParamCatalogTest`:
  - `coversExactlyTheValidatorRules`: `ruleCodes()` equals the 18 codes now in `ProfileParamValidator.NUMBERS` (HALAL_CERT_GATE, WATER_ACTIVITY, AQL_SAMPLING, Q10_SHELF_LIFE, BAKERS_PERCENT, MOISTURE_CURVE, NET_WEIGHT, MAP_GAS, PU_STERILITY, RAPID_COOLING, FREEZING_TIME, FRYING_OIL, BRINE, SEASONING_RATIO, PEARSON_STANDARDIZATION, FERMENTATION, CIP_VERIFY, CHANGEOVER).
  - `optionalNumbersAreNotRequired`: `fields("PU_STERILITY")` has `maxPu` with `required=false`. `fields("MAP_GAS")` has `co2MinPct`/`co2MaxPct` not required.
  - `boundsMatch`: `fields("Q10_SHELF_LIFE")` → `q10` is POSITIVE with `max = 10`, `staleAfterMinutes` is optional, POSITIVE, `wholeNumber=true`. `fields("FRYING_OIL")` → `maxHours`, `maxBatches` are optional and NON_NEGATIVE. `fields("BRINE")` → `nitriteMaxPpm` is optional and NON_NEGATIVE.
  - `changeoverHasARequiredList`: `fields("CHANGEOVER")` = one field `incompatible`, type LIST, required.
  - `unknownCodeThrows`.
  - `requiresItemOnlyForPackOut`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=RuleParamCatalogTest`. Expected: compile failure (class missing).
- [ ] **Step 3: Implement `RuleParamCatalog`** by moving the five maps out of `ProfileParamValidator` into one ordered `Map<String, List<ParamField>>`. Field order inside each rule = the order the validator lists them today. `max` is set only for `q10` (10).
- [ ] **Step 4: Change `ProfileParamValidator.validate`** so the presence, type, POSITIVE, NON_NEGATIVE, `max` and `wholeNumber` checks loop over `RuleParamCatalog.fields(ruleCode)`. Keep every error message text the same. Keep the cross-field checks (`processRules`, `pairOrdered`, AQL and a_w ordering) as they are. `requiresItem` delegates to the catalog.
- [ ] **Step 5: Run** `./mvnw -q test -Dtest=RuleParamCatalogTest,ProfileParamValidatorTest,ProcessProfileServiceUnitTest`. Expected: all PASS, with no change to `ProfileParamValidatorTest`.
- [ ] **Step 6: Commit** `git commit -m "rule param catalog as single source for profile validation"` with the three files.

### Task 2: Rule input fields from input records

**Files:**
- Create: `fms-backend/src/main/java/com/pms/engine/core/OptionalInput.java`
- Create: `fms-backend/src/main/java/com/pms/process/RuleInputCatalog.java`
- Modify: `fms-backend/src/main/java/com/pms/engine/rules/BrineInput.java` (annotate `productWaterMassKg`, `nitritePpm`)
- Test: `fms-backend/src/test/java/com/pms/process/RuleInputCatalogTest.java`

**Interfaces:**
- Produces:
  ```java
  // com.pms.engine.core — marks a record component the rule accepts as null
  @Retention(RUNTIME) @Target(RECORD_COMPONENT) public @interface OptionalInput { }

  // com.pms.process (package-private)
  final class RuleInputCatalog {
      enum InputType { NUMBER, INTEGER, TEXT, BOOLEAN, DATETIME, GROUP }
      record InputField(String key, InputType type, boolean required, List<InputField> fields /* GROUP only, else empty */) { }
      static List<InputField> of(Class<?> recordType);
  }
  ```
- Type mapping: `BigDecimal`/`double`/`Double` → NUMBER; `int`/`Integer`/`long`/`Long` → INTEGER; `String` → TEXT; `boolean`/`Boolean` → BOOLEAN; `Instant` → DATETIME; `List<R>` where `R` is a record → GROUP with `R`'s fields. Anything else → `IllegalStateException` naming the record and component, so a new rule with an unsupported type fails a test, not a screen. `required = !annotated @OptionalInput && !primitive-with-default`. Primitives are always required.

- [ ] **Step 1: Write the failing tests:**
  - `everyRegisteredRuleMapsCleanly`: for each code in `new RuleRegistry().codes()`, `RuleInputCatalog.of(inputType)` does not throw and is non-empty.
  - `thermalIsOneRequiredReadingGroup`: `of(ThermalInput.class)` = `[readings GROUP required [at DATETIME required, tempC NUMBER required]]`.
  - `brineOptionalFieldsAreMarked`: `productWaterMassKg` and `nitritePpm` are `required=false`, `saltMassKg` is `required=true`.
  - `fryingBatchCountIsInteger`: `batchCount` is INTEGER, required.
  - `unsupportedTypeFailsLoudly`: a test-local `record Bad(java.util.Map<String,Object> x)` throws `IllegalStateException` whose message contains `Bad` and `x`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=RuleInputCatalogTest`. Expected: compile failure.
- [ ] **Step 3: Implement** `OptionalInput` and `RuleInputCatalog` (reflection over `getRecordComponents()`, generic type from `getGenericType()`). Annotate the two `BrineInput` components. Read each registered rule's `evaluate` for other components it null-checks as optional, and annotate those too. If none, leave them required.
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=RuleInputCatalogTest,RuleRegistryTest,ProcessCheckServiceUnitTest` → PASS. Also run `-Dtest=StandaloneArchitectureTest` → PASS.
- [ ] **Step 5: Commit** `"rule input fields read from input records"`.

### Task 3: Catalog endpoints

**Files:**
- Modify: `fms-backend/src/main/java/com/pms/process/ProcessController.java`, `ProcessDtos.java`, `ProcessCheckService.java`
- Modify: `fms-backend/src/main/java/com/pms/engine/profile/ProfileController.java`, `ProfileDtos.java`
- Test: `fms-backend/src/test/java/com/pms/process/ProcessApiIT.java`, `fms-backend/src/test/java/com/pms/engine/profile/ProfileApiIT.java`

**Interfaces:**
- Consumes: `RuleParamCatalog` (Task 1), `RuleInputCatalog` (Task 2).
- Produces (JSON, consumed by Task 5):
  - `GET /api/v1/process/rules` (`PROCESS_VIEW`) → `RuleEntry[]`, sorted by code. This replaces today's `string[]`, which has no client.
    `{ "code": "BRINE", "inputFields": InputField[], "paramFields": ParamField[] }`
    InputField JSON: `{ key, type, required, fields }`.
  - `GET /api/v1/engine/profiles/rules` (`PROFILE_VIEW`) → `ProfileRuleEntry[]` sorted by code: `{ "code", "requiresItem", "paramFields": ParamField[] }`.
    ParamField JSON: `{ key, type, required, bound, max, wholeNumber }` (`max` omitted or null when unset).

- [ ] **Step 1: Change the test** `ProcessApiIT.listsTheNineRules` → `listsTheNineRulesWithFields`: length 9; the entry with `code=="BRINE"` has `inputFields[?(@.key=='nitritePpm')].required == false` and `paramFields[0].key == "saltMinPct"`. Add `ProfileApiIT.listsProfileRuleCatalog`: 18 entries; `NET_WEIGHT.requiresItem == true`; `Q10_SHELF_LIFE` param `q10` has `max == 10`; a user without `PROFILE_VIEW` gets 403.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ProcessApiIT,ProfileApiIT`. Expected: the two tests FAIL.
- [ ] **Step 3: Implement** both endpoints. `ProcessCheckService` gets `List<RuleEntry> catalog()`, which builds from `registry` + both catalogs. The profile endpoint maps `RuleParamCatalog` straight to its DTO.
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=ProcessApiIT,ProfileApiIT,StandaloneArchitectureTest` → PASS.
- [ ] **Step 5: Commit** `"serve rule catalog for process checks and profiles"`.

### Task 4: Shared flag display (web)

**Files:**
- Create: `fms-web/src/components/flags/flagLabels.ts`
- Create: `fms-web/src/components/flags/FlagChips.tsx`
- Create: `fms-web/src/components/flags/types.ts`
- Test: `fms-web/src/components/flags/FlagChips.test.tsx`

**Interfaces:**
- Produces:
  ```ts
  export type Severity = "INFO" | "WARN" | "BLOCK";
  export interface Flag { code: string; severity: Severity | string }
  export interface RuleResult { traceId: string; metrics: Record<string, unknown>; flags: Flag[]; blocking: boolean }
  export const FLAG_LABELS: Record<string, string>;
  export function flagLabel(code: string): string;          // label or the code itself
  export function FlagChips(props: { flags: Flag[]; dense?: boolean }): JSX.Element;
  export function RuleResultCard(props: { result: RuleResult; title?: string }): JSX.Element; // metrics table + chips + "Blocks" alert when blocking
  ```
- Colours: BLOCK → `error`, WARN → `warning`, INFO → `info`, anything else → `default`. BLOCK chips carry a "blocks" icon (`Block` from `@mui/icons-material`) and `aria-label="<label> (blocks)"`.
- `FLAG_LABELS` covers every flag code the backend emits today (take them from the flag-code list in `docs/domain/food-factory-formulas-and-process-rules.md` plus the `HALAL_*`, `BPOM_*`, `LOT_*` hold codes). Labels are short English sentences, e.g. `UNDER_SALTED_SPOILAGE_RISK: "Under-salted — spoilage risk"`.

- [ ] **Step 1: Write the failing tests:**
  - shows the label for a known code and the raw code for `"SOMETHING_NEW"`;
  - an unknown severity `"WEIRD"` renders without crashing, with a default-colour chip;
  - a BLOCK flag has accessible name `"… (blocks)"`;
  - `RuleResultCard` with `blocking: true` shows an alert `"This result blocks the step"`; with `false`, no alert;
  - `RuleResultCard` renders each metric key and value (numbers as given, no rounding by the web);
  - empty `flags` shows `"No flags"`.
- [ ] **Step 2: Run** `npm test -- src/components/flags` in `fms-web`. Expected: FAIL (module missing).
- [ ] **Step 3: Implement** the three files.
- [ ] **Step 4: Run** the same command → PASS. Run `npm run lint` → clean.
- [ ] **Step 5: Commit** `"shared flag chips and rule result card"`.

### Task 5: Catalog-drawn `RuleForm` (web)

**Files:**
- Create: `fms-web/src/features/rules/types.ts`, `fms-web/src/features/rules/api.ts`, `fms-web/src/features/rules/hooks.ts`
- Create: `fms-web/src/features/rules/RuleForm.tsx`, `fms-web/src/features/rules/serverError.ts`
- Test: `fms-web/src/features/rules/RuleForm.test.tsx`, `fms-web/src/features/rules/serverError.test.ts`

**Interfaces:**
- Consumes: the JSON shapes from Task 3; `RuleResult` and `RuleResultCard` from Task 4; `apiClient`.
- Produces:
  ```ts
  export type InputType = "NUMBER" | "INTEGER" | "TEXT" | "BOOLEAN" | "DATETIME" | "GROUP";
  export interface InputField { key: string; type: InputType; required: boolean; fields: InputField[] }
  export interface ParamField { key: string; type: "NUMBER" | "LIST"; required: boolean; bound: "NONE" | "POSITIVE" | "NON_NEGATIVE"; max?: number | null; wholeNumber: boolean }
  export interface RuleEntry { code: string; inputFields: InputField[]; paramFields: ParamField[] }
  export interface ProfileRuleEntry { code: string; requiresItem: boolean; paramFields: ParamField[] }

  export const rulesApi: {
    processRules(): Promise<RuleEntry[]>;
    profileRules(): Promise<ProfileRuleEntry[]>;
  };
  export function useProcessRules(): UseQueryResult<RuleEntry[]>;   // staleTime: Infinity
  export function useProfileRules(): UseQueryResult<ProfileRuleEntry[]>;

  // Renders InputField[] or ParamField[]; calls onSubmit with a clean JSON object.
  export function RuleForm(props: {
    fields: InputField[] | ParamField[];
    onSubmit: (values: Record<string, unknown>) => Promise<unknown>;
    submitLabel?: string;            // default "Run check"
    defaultValues?: Record<string, unknown>;
  }): JSX.Element;

  // "profile param 'q10' must not exceed 10" → { field: "q10", message } when 'q10' is a field key, else { field: null, message }
  export function mapServerError(message: string, keys: string[]): { field: string | null; message: string };
  ```
- Rendering: NUMBER and INTEGER → text field with `inputMode="decimal"`/`"numeric"`, label = key split from camelCase ("saltMassKg" → "Salt mass kg"). DATETIME → `datetime-local`, sent as ISO UTC (`new Date(v).toISOString()`). BOOLEAN → checkbox. GROUP → a table of rows (`useFieldArray`) with "Add row" / remove. A required group starts with one empty row. LIST (param) → comma-separated text sent as a string array.
- Output: numbers are sent as JSON numbers. Empty optional fields are **left out** of the object. Required fields are checked client-side (required, number format with `.` decimal only, POSITIVE/NON_NEGATIVE, `max`, `wholeNumber`) before calling `onSubmit`.
- When `onSubmit` rejects with an axios error, `mapServerError(response.data.message, keys)` places the message on the field or above the form.

- [ ] **Step 1: Write the failing tests** (`RuleForm.test.tsx`, fields given inline as catalog JSON):
  - BRINE inputs: fill `saltMassKg=2`, `waterMassKg=98`, leave optionals empty → `onSubmit` called with exactly `{ saltMassKg: 2, waterMassKg: 98 }`;
  - PU_STERILITY inputs (`ThermalInput`): one row shown; clear it and remove → submit shows `"Add at least one row"` and `onSubmit` is not called; two rows → submitted `readings` has 2 items with ISO `at` strings and numeric `tempC`;
  - typing `1,5` in a NUMBER field shows `"Use a dot for decimals"` and blocks submit;
  - Q10 params: `q10=11` shows `"Must be at most 10"`; `staleAfterMinutes=2.5` shows `"Must be a whole number"`;
  - `onSubmit` rejecting with `{ response: { data: { message: "profile param 'q10' must not exceed 10" } } }` shows that text under the `q10` field;
  - a rejection message with no known key shows in an alert above the form.
  - `serverError.test.ts`: the key and no-key cases of `mapServerError`.
- [ ] **Step 2: Run** `npm test -- src/features/rules` → FAIL.
- [ ] **Step 3: Implement** the files.
- [ ] **Step 4: Run** `npm test -- src/features/rules` → PASS. Then the full `npm test` and `npm run lint` → PASS and clean.
- [ ] **Step 5: Commit** `"catalog-drawn rule form"`.

### Task 6: Slice check

- [ ] **Step 1:** Run `./mvnw -q test "-Dtest=!*IT"`, then `./mvnw -q test -Dtest=ProcessApiIT,ProfileApiIT,EngineApiIT` in `fms-backend` → all PASS.
- [ ] **Step 2:** Run `npm test` and `npm run build` in `fms-web` → PASS. This slice adds no page; slices 2–7 mount `FlagChips`, `RuleResultCard` and `RuleForm`.
- [ ] **Step 3:** Start the backend (`docker compose up -d pms-postgres` and run the app), call `GET /api/v1/process/rules` and `GET /api/v1/engine/profiles/rules` with an admin token. Confirm 9 and 18 entries with fields.
