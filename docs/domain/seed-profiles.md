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
