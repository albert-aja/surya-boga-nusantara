> Source: user, 2026-12-17. Authoritative for rule names, flags and formula shapes.

# Surya Boga Nusantara — Food Factory Formulas & Process Rules

## Scope & Philosophy
- **Company Anchor:** Surya Boga Nusantara (strictly inside-the-factory operations; no e-commerce, no retail storefront, no external freight/distribution).
- **Food Coverage:** **Factory-processed foods ONLY** (snacks, chips, extruded puffs, industrial baked/dried goods, dairy, beverages, sauces, ferments, pickles, chocolate, processed meats/seafood, canned & ready-to-eat meals).
- **Explicit Exclusions:** No "real food" / kitchen / commissary prep (reserved for a separate future project), and no retail profit/pricing/P&L.
- **System Scope:** Advanced **TWMS + PMS + Process Control** covering buying, food production, packaging creation & product packing (supporting both ready-made purchased packaging and in-house converted/crafted packaging; retail packs, bulk packs, or both), lot genealogy, cold-chain warehouse management, and **factory operational cost only** (material roll-up + giveaway/scrap/shrinkage loss cost).
- **Engine Design:** Deterministic, flag-driven calculations with versioned profiles (`ProcessProfile` / `FormulaConfig`) and auditable `CalculationTrace` records.

---

## 1. Receiving & Raw Material Intake
- **Incoming Acceptance Sampling (AQL / Defect Rate)**
  - **Formula:** $\text{Defect \%} = \frac{\text{Defective Units}}{\text{Sample Size}} \times 100$, evaluated against Acceptance Quality Limit (AQL) thresholds.
  - **Applies to:** Incoming industrial ingredients, grains/flours, processed inputs, and packaging materials (film rolls, pouches, containers, cartons).
  - **Flags:** `LOT_ACCEPTED`, `CONDITIONAL_USE_REWORK`, `LOT_REJECTED_RETURN`.
- **Water Activity ($a_w$) & Moisture Risk Check**
  - **Formula:** Compare measured $a_w$ ($0.00$–$1.00$) and moisture % against microbial/storage bands ($< 0.60$ shelf-stable, $0.60\text{–}0.85$ mold/yeast risk, $> 0.85$ bacterial growth risk).
  - **Applies to:** Flours, dry mixes, spices, dried ingredients, snacks, jerky, nuts.
  - **Flags:** `SAFE_DRY_STORAGE`, `MOLD_RISK_HIGH`, `REQUIRES_REDRYING`.
- **Raw Material Standardization (Mass Balance / Pearson Square)**
  - **Formula:** Compute exact mass/volume of high-concentration and low-concentration streams needed to reach target fat %, Brix, or acidity.
  - **Applies to:** Dairy (milk fat), fruit juices, sauces, chocolate.
  - **Flags:** `DOSING_ADJUSTED`, `OUT_OF_CORRECTION_RANGE`.

---

## 2. Formulation, Mixing & Prep
- **Baker's Percentage & Dynamic Batch Scaling**
  - **Formula:** Ingredient mass $= \text{Base Mass} \times \frac{\text{Ingredient \%}}{100}$, scaled to mixer capacity or target batch yield.
  - **Applies to:** Industrial doughs, noodles, batters, extruded snacks, crackers, biscuits, meat emulsions.
  - **Flags:** `MIXER_OVER_CAPACITY`, `HYDRATION_OUT_OF_SPEC`.
- **Brine / Salinity & Curing Equilibrium**
  - **Formula:** $\text{Final Salt \%} = \frac{\text{Salt Mass}}{\text{Water Mass} + \text{Product Water Mass} + \text{Salt Mass}}$, plus nitrite/nitrate ppm safety caps.
  - **Applies to:** Pickles, cured/processed meats & sausages, cheese brining, salted/processed fish.
  - **Flags:** `NITRITE_LIMIT_EXCEEDED`, `UNDER_SALTED_SPOILAGE_RISK`.
- **Seasoning / Coating Ratio**
  - **Formula:** Track seasoning/oil/slurry mass applied per kg of base snack/cracker/nut in coating drums.
  - **Applies to:** Chips, extruded puffs, coated nuts, crackers.
  - **Flags:** `SEASONING_UNDER_APPLIED`, `SEASONING_OVER_APPLIED`, `CLUMPING_RISK`.
- **Allergen Cross-Contact & Line Sequence Matrix**
  - **Formula:** Evaluate allergen transition from $\text{Batch}_N$ to $\text{Batch}_{N+1}$ (e.g., peanuts, dairy/cheese, soy, wheat/gluten).
  - **Applies to:** Multi-product and shared seasoning/packaging lines.
  - **Flags:** `WET_CLEAN_REQUIRED`, `ALLERGEN_CHANGEOVER_BLOCK`, `SEQUENCE_OPTIMAL`.

---

## 3. Thermal Processing (Cooking, Killing Pathogens & Cooling)
- **Pasteurization Units ($PU$) & Commercial Sterility ($F_0$)**
  - **Formula:** $PU = \sum \Delta t \cdot 10^{(T - T_{\text{ref}})/z}$ (or $F_0$ equivalent) accumulated across intervals.
  - **Applies to:** Milk, juice, beer, canned goods, sauces, ready-to-eat meals.
  - **Flags:** `KILL_STEP_VERIFIED`, `UNDER_PROCESSED_HOLD`, `OVER_PROCESSED_QUALITY_LOSS`.
- **Two-Stage Rapid Cooling Compliance (Danger Zone Timer)**
  - **Formula:** Track elapsed time across cooling bands (e.g., $60^\circ\text{C} \to 21^\circ\text{C}$ within 2h; $21^\circ\text{C} \to 5^\circ\text{C}$ within 4h).
  - **Applies to:** Cooked processed meats, industrial soups, sauces, ready-to-eat meals.
  - **Flags:** `COOLING_ON_TRACK`, `DANGER_ZONE_BREACH_QUARANTINE`.
- **Thermal Load & Blast Freezing Time (Plank's Equation Approximation)**
  - **Formula:** Estimate freezing/chilling duration from product thickness, initial vs. target temperature, latent heat, and freezer air temp/velocity.
  - **Applies to:** Frozen processed foods, ice cream, frozen seafood/meat products.
  - **Flags:** `SLOW_FREEZE_ICE_CRYSTAL_RISK`, `CORE_TEMP_NOT_REACHED`.
- **Frying Oil Degradation (TPM / FFA Tracking)**
  - **Formula:** Track Total Polar Materials (TPM %) and Free Fatty Acids (FFA %) across operating hours and batch counts.
  - **Applies to:** Potato/cassava/banana chips, fried snacks, instant noodles.
  - **Flags:** `OIL_FILTER_NEEDED`, `OIL_DISCARD_MANDATORY`.

---

## 4. Fermentation, Drying & Aging
- **Fermentation Kinetics (Brix / pH Attenuation & Drift)**
  - **Formula:** Track $\Delta \text{Brix}/\Delta t$ and $\Delta \text{pH}/\Delta t$ against strain profile and temperature drift adjustments.
  - **Applies to:** Yogurt, kombucha, beer, wine, soy sauce, industrial kimchi, commercial sourdough starters.
  - **Flags:** `STAGE_LAG`, `STAGE_ACTIVE`, `STAGE_CONDITIONING`, `HARVEST_WINDOW_OPEN`, `HARVEST_WINDOW_MISSED`, `TEMP_DRIFT_WARM`, `TEMP_DRIFT_COOL`, `STUCK_FERMENTATION`, `OVER_ACIDIFICATION_RISK`, `CONTAMINATION_OR_ANOMALY`.
- **Drying, Baking & Roasting Moisture Curve**
  - **Formula:** $\text{Moisture Loss \%} = \frac{W_{\text{initial}} - W_{\text{current}}}{W_{\text{initial}}} \times 100$; project time to target moisture or $a_w$.
  - **Applies to:** Beef jerky, dried fruit, pasta, tea leaves, coffee roasting, milk powder, roasted nuts, baked/extruded snacks.
  - **Flags:** `TARGET_DRYNESS_HIT`, `OVER_DRYING_YIELD_LOSS`, `CASE_HARDENING_RISK`.

---

## 5. Packaging Creation, Filling & Quality Control
- **Packaging Conversion Yield & Scrap (In-House Packaging Creation)**
  - **Formula:** Compare raw packaging input (film rolls, sheet stock, preforms) against usable formed pouches/containers/cartons and logged conversion scrap.
  - **Applies to:** In-house packaging creation/conversion runs (alongside purchased ready-made packaging lots).
  - **Flags:** `CONVERSION_SCRAP_HIGH`, `PACKAGING_LOT_RELEASED`, `PACKAGING_LOT_HOLD`.
- **Net Weight Compliance & Overfill ("Giveaway")**
  - **Formula:** Compare sample weights against legal Maximum Allowable Variation (MAV); $\text{Giveaway} = (\bar{W}_{\text{actual}} - W_{\text{label}}) \times \text{Units}$, with optional operational giveaway cost calculation.
  - **Applies to:** All retail-pack and bulk-pack finished SKUs.
  - **Flags:** `UNDERWEIGHT_LEGAL_STOP`, `HIGH_GIVEAWAY_RECALIBRATE_FILLER`.
- **Modified Atmosphere Packaging (MAP) Gas Ratio & Seal Integrity**
  - **Formula:** Check residual $\text{O}_2\%$ and $\text{CO}_2/\text{N}_2$ headspace ratios against product specs.
  - **Applies to:** Chips/snacks, coffee bags, MAP-packed processed trays.
  - **Flags:** `SEAL_LEAK_SUSPECTED`, `HIGH_RESIDUAL_OXYGEN`.
- **CIP (Clean-in-Place) Sanitation Verification**
  - **Formula:** Verify continuous time-at-temperature, chemical conductivity/concentration, and flow rate across wash/rinse/sanitize steps.
  - **Applies to:** Beverages, dairy, sauces, liquid and vessel lines.
  - **Flags:** `CIP_VERIFIED`, `CIP_FAILED_RESANITIZE`.

---

### Packaging match gate (`PACKAGING_MATCH`)
The printed packaging on the line must be the art the packing order pinned at release: brand, flavor, pack size, market, plant and spec version. No parameters.
  - **Flags:** `PACKAGING_MATCH_VERIFIED`, `PACKAGING_MISMATCH_BLOCK`, with a reason for every difference: `NO_SPEC_PINNED`, `NO_ART_RECORDED`, `LOT_NOT_ISSUED_TO_WO`, `FLAVOR_MISMATCH`, `PACK_SIZE_MISMATCH`, `MARKET_MISMATCH`, `PLANT_MISMATCH`, `SPEC_VERSION_OLD`.

## 6. Storage, Efficiency & Factory-Wide Operations
- **Cold-Storage Thermal Decay ($Q_{10}$) & FEFO Scoring**
  - **Formula:** $\text{Multiplier} = Q_{10}^{(T - T_{\text{ref}})/10}$; deduct elapsed hours $\times$ multiplier plus door-open excess penalties; rank FEFO dispatch priority.
  - **Applies to:** Chilled/frozen warehouses and perishable processed batches.
  - **Flags:** `DEFROST_ACTIVE`, `DOOR_EVENT_LOGGED`, `TELEMETRY_STALE`, `THERMAL_EXCURSION_MINOR`, `THERMAL_EXCURSION_CRITICAL`, `ACCELERATED_DECAY`, `COMPRESSOR_DRIFT`, `SHELF_LIFE_LOW`, `SHELF_LIFE_EXPIRED`.
- **OEE (Overall Equipment Effectiveness)**
  - **Formula:** $\text{OEE} = \text{Availability} \times \text{Performance} \times \text{Quality}$.
  - **Applies to:** Food production, packaging creation, and packing lines.
  - **Flags:** `BOTTLENECK_DETECTED`, `EXCESSIVE_DOWNTIME`, `HIGH_SCRAP_RATE`.
- **Mass Balance, Unexplained Shrinkage & Operational Loss Cost**
  - **Formula:** $\text{Shrinkage} = \text{Raw Input} - (\text{Good Output} + \text{Logged Scrap} + \text{Expected Moisture/Process Loss})$; roll up raw + packaging material cost and operational loss cost (scrap, giveaway, quarantine, shrinkage).
  - **Applies to:** Factory-wide yield and cost reconciliation.
  - **Flags:** `UNACCOUNTED_LOSS_INVESTIGATE`, `YIELD_ON_TARGET`.
- **Lot Traceability (Forward & Backward Recall Graph)**
  - **Formula:** Traverse directed batch lineage graph from Raw Material Lot + Packaging Lot (purchased or in-house crafted) $\to$ Intermediate/Bulk Batch $\to$ Finished Goods Lot (retail or bulk SKU) $\to$ Case/Pallet.
  - **Applies to:** All regulated batches, ingredients, and packaging lots.
  - **Flags:** `RECALL_IMPACT_CALCULATED`, `QUARANTINE_PROPAGATED`.

---

## Reusable Calculation Engine Patterns
1. **Cumulative Time-Series Engines:** Shelf-life decay ($Q_{10}$), Pasteurization ($PU$/$F_0$), Fermentation kinetics, Cooling timers, Frying oil TPM/FFA, Drying curves.
2. **Threshold & Recipe Engines:** AQL sampling, $a_w$ checks, Pearson square/mass balance, Baker's percentage scaling, Brine/salinity, Seasoning ratios, Packaging conversion yield/scrap, CIP verification, Net weight/giveaway, MAP gas checks, OEE, Mass balance/shrinkage & operational cost.
3. **Graph & Sequence Engines:** Allergen changeover rules, Forward/backward lot traceability.

---

## Compliance addendum (user decision, 2026-12-17): BPOM (CPPOB) and Halal (SJPH), factory level only
In scope, operationally. Out of scope: government portal filings, legal label approvals, administrative paperwork.
- **Halal certificate & expiry gating at receiving**, for both ingredients and food-contact packaging.
- **Halal line/zone segregation**, reusing the allergen changeover engine.
- **BPOM registration / batch-code metadata** on finished SKUs.
- **Audit-ready CPPOB/SJPH traceability dossiers** built from `CalculationTrace` and the lot genealogy graph.
