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
