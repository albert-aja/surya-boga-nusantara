# Example process profile parameters (seed values)

These are **example** values for setup and tests. They are not legal limits. Each profile goes live only after approval through the profile flow (`POST /api/v1/engine/profiles`, then submit, then approve by someone other than the author).

| Rule code | Params |
|---|---|
| `HALAL_CERT_GATE` | `{"expiringSoonDays": 30}` |
| `WATER_ACTIVITY` | `{"shelfStableBelow": 0.60, "moldRiskMax": 0.85, "moistureMaxPct": 12}` |
| `AQL_SAMPLING` | `{"acceptMaxDefectPct": 2.0, "conditionalMaxDefectPct": 4.0}` |
| `BAKERS_PERCENT` | `{"mixerMaxKg": 20, "hydrationMinPct": 60, "hydrationMaxPct": 70}` |
| `MOISTURE_CURVE` | `{"targetLossPct": 12, "overDryMarginPct": 3, "maxRatePctPerHour": 8}` |
| `NET_WEIGHT` | `{"labelWeightG": 500, "mavG": 15, "giveawayWarnG": 5, "maxT1SharePct": 2.5}` |
| `MAP_GAS` | `{"o2MaxPct": 2.0, "co2MinPct": 20, "co2MaxPct": 40}` |
| `Q10_SHELF_LIFE` | `{"q10": 2.0, "refTempC": 4, "lowHours": 24, "staleAfterMinutes": 30}` |

Notes:
- Profiles are per factory. An item-specific profile (set `itemId`) wins over the factory-wide one.
- Receiving a Halal-required item needs an active `HALAL_CERT_GATE` profile in that factory, or posting fails with `HALAL_PROFILE_MISSING`.
- Mark an item as Halal-required with `PUT /api/v1/compliance/items/{itemId}` (`{"halalRequired": true}`).
- Batch plans and moisture checks are advisory: flags are stored with a `CalculationTrace` and shown, but they do not block a work order.
- `BAKERS_PERCENT` and `MOISTURE_CURVE` profiles can be item-specific (the work-order item) or factory-wide.

## Setting up a BPOM finished-goods item (pack-out)
1. Make sure the item is lot tracked.
2. `PUT /api/v1/compliance/items/{itemId}/release-rules` with `{"bpomRequired": true, "qaReleaseRequired": true, "bpomRegNo": "...", "batchCodePattern": "PRD-\\d{4}-\\d{3}"}` (needs `HALAL_MANAGE`, org-wide). The pattern must match the whole lot number.
3. Create and approve item-specific `NET_WEIGHT` and `MAP_GAS` profiles (use `itemId`, so each pack size and each pack type has its own label weight). A retail pack and a bulk pack are different items.
4. Production output for this item now starts in QUARANTINE.
5. Record checks: `POST /api/v1/packing/lots/{lotId}/checks/net-weight` and `/checks/map` (needs `PACK_CHECK`).
6. Release: `POST /api/v1/packing/lots/{lotId}/qa-release` (needs `QA_RELEASE`). It is refused while a latest check is blocking, a Halal hold is open, or the BPOM metadata is incomplete.
- Packing is a normal work order that takes the bulk lot plus packaging; its genealogy links the bulk lot to the packed lot.

## Cold chain and FEFO setup
1. Approve a `Q10_SHELF_LIFE` profile for the item (or factory-wide). `staleAfterMinutes` is optional; when set, a warehouse with no reading newer than that is flagged `TELEMETRY_STALE`.
2. Record temperatures per warehouse: `POST /api/v1/cold-chain/warehouses/{warehouseId}/readings` (needs `COLD_RECORD`). A warehouse is the temperature zone. Before its first reading a lot is assumed to sit at `refTempC`.
3. Rank lots: `GET /api/v1/cold-chain/fefo?factoryId=&warehouseId=&itemId=` (needs `COLD_VIEW`). Lots are ordered by effective remaining life (shelf life minus Q10-weighted time), not by plain expiry date. The ranking is advisory and writes no trace.
4. Record a traced assessment of one lot: `POST /api/v1/cold-chain/lots/{lotId}/assessment`.
- Pack-out checks and QA release now need the claimed factory to actually hold stock of the lot. A lot with an active item-specific `NET_WEIGHT` or `MAP_GAS` profile cannot leave quarantine by any route until it has a check.
- Reservations still allocate by plain expiry (`ReservationService`), not by effective remaining life.

## Trace graph and recall flow
1. Open a recall with the suspect lot as a subject (`POST /api/v1/qc/recalls`, then `POST /{id}/subjects`).
2. Find downstream stock: `POST /api/v1/qc/recalls/{id}/trace` (existing, forward only, 5 hops).
3. Find everything touched: `POST /api/v1/qc/recalls/{id}/trace-blast-radius` (new). It walks back to the input lots, then forward from every input lot, so lots made from the same suspect input show up as siblings. It adds warehouse and work-order findings and never overwrites existing ones.
4. Review the findings, then `POST /api/v1/qc/recalls/{id}/quarantine` (existing) quarantines every lot named by a finding.
5. Read the graph any time: `GET /api/v1/trace/lots/{lotId}/graph?direction=FORWARD|BACKWARD|BLAST_RADIUS&maxDepth=5` or `GET /api/v1/trace/lots/graph?lotNo=...` (needs `TRACE_VIEW`).
- A lot under an active recall cannot return to AVAILABLE by any route (QA release, QC pass, NCR, expiry extension) while it has a QUARANTINED finding or is a LOT subject of the recall. A QUARANTINED finding lifts when it becomes CLEARED (investigated, not affected), RETURNED, REPLACED or DISPOSED, or when the recall is CLOSED. A subject lot is held until the recall is CLOSED. FOUND findings are suspects and do not hold a lot until the quarantine step. Mark a false positive CLEARED (`PUT /api/v1/qc/recalls/{id}/findings/{findingId}` with status `CLEARED`).
- `trace-blast-radius` refuses to record a partial result: if the graph hit the 500-lot limit it answers 409 `GRAPH_TRUNCATED` unless the request sets `acceptTruncated: true`. When trimmed, downstream lots are kept ahead of upstream ones.
- Limits: lineage is per work order (every input lot is linked to every output lot of that work order, so a recall over-reaches rather than misses); default 5 hops, at most 10; at most 500 lots per graph (`truncated` is reported); only work orders in factories the caller may see are followed; packaging lots appear only if they were issued through a work order; lots issued then returned are still linked.

## Process rule checks (heat, cooling, freezing, oil, brine, seasoning, Pearson, fermentation, CIP)
Nine pure rules run through one endpoint. All values below are **example values, not legal or product limits**: the factory's food-safety lead sets the real ones and approves them like any other profile.

Call sequence:
1. Approve a profile: `POST /api/v1/engine/profiles` (`ruleCode`, optional `itemId`, `effectiveFrom`, `params`), then approve it. The params are validated when it is created.
2. Run a check: `POST /api/v1/process/rule-checks` (needs `PROCESS_CHECK`, `Idempotency-Key` header). Body: `{"factoryId", "ruleCode", "itemId"?, "subjectType", "subjectId", "deviceTime", "input": {...}}`. `subjectType` is `WORK_ORDER`, `LOT`, `EQUIPMENT`, `WAREHOUSE` or `BATCH`; the subject is a reference and is not checked for existence. `input` is checked strictly: an unknown field is `INPUT_INVALID`.
3. Read back: `GET /api/v1/process/rule-checks?factoryId=&subjectType=&subjectId=&limit=` (needs `PROCESS_VIEW`), newest first, at most 100. `GET /api/v1/process/rules` lists the codes.
- The response has `traceId`, `metrics`, `flags` and `blocking` (true when any flag is `BLOCK`). Results are advisory in this release: nothing here stops a work order or a lot by itself.
- Errors: `UNKNOWN_RULE`, `SUBJECT_INVALID`, `INPUT_INVALID`, `PROFILE_MISSING`, `RULE_INPUT_INVALID`.

| Rule | Example profile params | Example input | Flags |
|---|---|---|---|
| `PU_STERILITY` | `{"refTempC": 60, "zC": 10, "targetPu": 100, "maxPu": 150}` (`maxPu` optional) | `{"readings": [{"at": "2026-12-18T01:00:00Z", "tempC": 60}, ...]}` | `KILL_STEP_VERIFIED`, `UNDER_PROCESSED_HOLD`, `OVER_PROCESSED_QUALITY_LOSS` |
| `RAPID_COOLING` | `{"hotC": 60, "midC": 21, "coldC": 5, "stage1MaxMinutes": 120, "stage2MaxMinutes": 240}` | `{"readings": [...], "asOf": "2026-12-18T04:00:00Z"}` | `COOLING_ON_TRACK`, `DANGER_ZONE_BREACH_QUARANTINE` |
| `FREEZING_TIME` | `{"freezingPointC": -1, "targetCoreC": -18, "densityKgM3": 1000, "latentHeatJPerKg": 250000, "conductivityWPerMK": 1.1, "filmCoeffWPerM2K": 20, "shapeP": 0.5, "shapeR": 0.125, "slowFactor": 1.25}` | `{"thicknessM": 0.05, "airTempC": -30, "actualHours": 4.0, "finalCoreTempC": -19}` | `SLOW_FREEZE_ICE_CRYSTAL_RISK`, `CORE_TEMP_NOT_REACHED` |
| `FRYING_OIL` | `{"tpmFilterPct": 18, "tpmDiscardPct": 24, "ffaFilterPct": 1.5, "ffaDiscardPct": 2.5, "maxHours": 40, "maxBatches": 30}` (last two optional) | `{"tpmPct": 20, "ffaPct": 1.0, "operatingHours": 12, "batchCount": 9}` | `OIL_FILTER_NEEDED`, `OIL_DISCARD_MANDATORY` |
| `BRINE` | `{"saltMinPct": 2.0, "nitriteMaxPpm": 150}` (`nitriteMaxPpm` needed only when nitrite is sent) | `{"saltMassKg": 3, "waterMassKg": 90, "productWaterMassKg": 8, "nitritePpm": 120}` | `UNDER_SALTED_SPOILAGE_RISK`, `NITRITE_LIMIT_EXCEEDED` |
| `SEASONING_RATIO` | `{"minGPerKg": 8, "maxGPerKg": 12, "clumpingGPerKg": 15}` | `{"seasoningKg": 1.0, "baseKg": 100}` | `SEASONING_UNDER_APPLIED`, `SEASONING_OVER_APPLIED`, `CLUMPING_RISK` |
| `PEARSON_STANDARDIZATION` | `{}` | `{"lowPct": 3, "highPct": 33, "targetPct": 12, "batchMassKg": 100}` | `DOSING_ADJUSTED`, `OUT_OF_CORRECTION_RANGE` |
| `FERMENTATION` | `{"targetTempC": 30, "tempToleranceC": 2, "lagHours": 6, "activeBrixDropPerHour": 0.2, "targetPh": 4.4, "overAcidPh": 3.6, "harvestStartHours": 48, "harvestEndHours": 96, "anomalyBrixRise": 0.3, "anomalyPhRise": 0.2}` | `{"readings": [{"at": "...", "brix": 10, "ph": 5.0, "tempC": 30}, ...], "asOf": "..."}` | one of `STAGE_LAG`, `STAGE_ACTIVE`, `STAGE_CONDITIONING`, `STUCK_FERMENTATION`; plus `HARVEST_WINDOW_OPEN`, `HARVEST_WINDOW_MISSED`, `TEMP_DRIFT_WARM`, `TEMP_DRIFT_COOL`, `OVER_ACIDIFICATION_RISK`, `CONTAMINATION_OR_ANOMALY` |
| `CIP_VERIFY` | `{"washMinMinutes": 10, "rinseMinMinutes": 5, "sanitizeMinMinutes": 5, "washMinTempC": 60, "sanitizeMinTempC": 80, "washConcMinPct": 0.5, "washConcMaxPct": 2.0, "sanitizeConcMinPct": 0.01, "sanitizeConcMaxPct": 0.02, "minFlowLpm": 20}` | `{"steps": [{"stage": "WASH", "durationMin": 10, "avgTempC": 60, "concentrationPct": 1.0, "flowLpm": 25}, {"stage": "RINSE", ...}, {"stage": "SANITIZE", ...}]}` | `CIP_VERIFIED`, `CIP_FAILED_RESANITIZE` |

Notes:
- Readings must be in strictly increasing time order. `RAPID_COOLING` uses the reading times as they are (no interpolation) and measures a stage still open at `asOf` up to `asOf`; the first reading at or above `hotC` starts the clock.
- `FREEZING_TIME` is Plank's approximation for a slab with one freezing point; `FERMENTATION` needs brix, pH and temperature in every reading; a missing `CIP_VERIFY` stage counts as a failed check; `BRINE` has no upper salt limit.
- The process module cannot verify that the subject exists, and an item-specific profile (set `itemId` on the call) wins over the factory-wide one.
