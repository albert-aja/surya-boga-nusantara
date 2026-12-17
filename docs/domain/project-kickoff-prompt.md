> Source: user, 2026-12-17. Authoritative for rule names, flags and formula shapes.

# Project Kickoff Prompt: Surya Boga Nusantara — Smart Food Factory System (TWMS + PMS + Process Control)

## Role & Context
Act as a Senior Systems Architect and Domain Expert in food manufacturing operations. We are designing an imaginary, backend-heavy smart food manufacturing platform for **Surya Boga Nusantara**—an industrial food company operating strictly **inside the factory walls** (no e-commerce, no retail storefront, no external freight/distribution management).

## Project Scope & Boundaries
- **Food Scope:** **Factory-processed foods ONLY** (e.g., snacks, chips, extruded puffs, baked/dried goods, dairy, beverages, sauces, ferments, pickles, chocolate, processed meats/seafood, canned/RTE meals).
- **Explicit Exclusions:**
  - **No "real food" / kitchen / commissary prep** (fresh restaurant/kitchen workflows are out of scope and reserved for a separate future project).
  - **No retail profit, selling price, or commercial P&L** (profit belongs to the store/commercial side).
- **System Category:** An **Advanced TWMS + PMS + Deterministic Process Control System** covering master data, lot-level warehouse/inventory management, production execution, packaging creation & packing, quality holds, traceability, and operational cost.

## End-to-End Operational Flow
1. **Buying & Intake (Receiving):**
   - Receive raw food ingredients and packaging materials into lot-tracked inventory.
   - Run incoming quality checks (AQL acceptance sampling, water activity $a_w$ & moisture risk, raw material standardization / Pearson square).
2. **Food Production (PMS):**
   - Execute work orders and batches across mixing/formulation, thermal processing, fermentation, drying/baking/roasting, seasoning/coating, and CIP sanitation.
   - Enforce allergen changeover sequencing, track OEE, and reconcile mass balance & unexplained shrinkage.
3. **Packaging — Dual Path (Buy vs. Craft In-House):**
   - Support **both** buying ready-made packaging (pouches, bottles, jars, cartons) **and** crafting/converting packaging in-house (e.g., forming pouches from film rolls, cutting/folding cartons, molding containers) with its own conversion runs, scrap tracking, and lot genealogy.
4. **Product Packing & Finished Goods:**
   - A single food recipe/batch can feed **individual retail packs** (grouped into shipper cases/cartons), **bulk packs** (for foodservice/B2B), or **both** as distinct finished SKUs.
   - Run line QC at pack-out: net weight compliance & filler overfill ("giveaway"), MAP gas ratio & seal integrity, packaging scrap, and QA hold/release gates before stock becomes dispatchable.
5. **Warehouse, Cold-Chain & Traceability (TWMS):**
   - Manage lot-level stock across ambient, chilled, frozen, and QA-hold zones.
   - Apply $Q_{10}$ cold-storage thermal decay and FEFO (First Expired, First Out) dispatch scoring.
   - Maintain a full forward & backward lot traceability / recall graph (Raw Material Lot + Packaging Lot → Intermediate/Bulk Batch → Finished Goods Lot → Case/Pallet).

## Financial Scope (Factory Cost Only)
- Track **operational factory cost only**:
  - Material cost roll-up (raw ingredients + packaging materials) into batches and finished retail vs. bulk SKUs.
  - Operational loss cost attached to quality/waste events (filler giveaway, scrap, discarded frying oil, quarantined batches, unexplained shrinkage).

## Core Engineering & Formula Engine Principles
- **Deterministic & Flag-Driven:** Operators log simple readings/checkpoints; the backend computes reliable, repeatable outcomes and raises explicit state flags (no black-box guesses or manual math).
- **Versioned Process Profiles:** Store science parameters, tolerances, and thresholds in configurable profiles rather than hardcoding magic numbers.
- **Immutable Audit Trail (`CalculationTrace`):** Every rule evaluation must record inputs, formula steps, profile version, derived metrics, cost impact, and flags raised.
- **Three Reusable Engine Patterns:**
  1. *Cumulative Time-Series Engines:* $Q_{10}$ shelf-life decay, Pasteurization ($PU$) / Sterility ($F_0$), Fermentation kinetics (Brix/pH drift), Rapid cooling timers, Frying oil degradation (TPM/FFA), Drying/moisture curves.
  2. *Threshold & Recipe Engines:* AQL sampling, $a_w$ checks, Mass balance/standardization, Baker's percentage scaling, Brine/salinity & nitrite caps, Seasoning/coating ratios, CIP verification, Net weight/giveaway, MAP gas checks, OEE, Shrinkage.
  3. *Graph & Sequence Engines:* Allergen changeover matrix, Forward/backward lot traceability & quarantine propagation.

## How We Will Work Together
- Start at the **conceptual and domain-architecture level** before jumping into database schemas, code, or UI screens.
- Keep the huge scope buildable by designing clean module boundaries and vertical slices (e.g., tracing one complete Buying → Crafting/Production → Packing → Cold-Storage/FEFO flow end-to-end).
- Ask clarifying questions whenever a domain rule or operational boundary needs a decision before locking it in.

**First Step:** Let's map out the high-level system modules, their boundaries, and how data and quality flags flow between them.
