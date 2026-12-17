# Example process profile parameters (seed values)

These are **example** values for setup and tests. They are not legal limits. Each profile goes live only after approval through the profile flow (`POST /api/v1/engine/profiles`, then submit, then approve by someone other than the author).

| Rule code | Params |
|---|---|
| `HALAL_CERT_GATE` | `{"expiringSoonDays": 30}` |
| `WATER_ACTIVITY` | `{"shelfStableBelow": 0.60, "moldRiskMax": 0.85, "moistureMaxPct": 12}` |
| `AQL_SAMPLING` | `{"acceptMaxDefectPct": 2.0, "conditionalMaxDefectPct": 4.0}` |

Notes:
- Profiles are per factory. An item-specific profile (set `itemId`) wins over the factory-wide one.
- Receiving a Halal-required item needs an active `HALAL_CERT_GATE` profile in that factory, or posting fails with `HALAL_PROFILE_MISSING`.
- Mark an item as Halal-required with `PUT /api/v1/compliance/items/{itemId}` (`{"halalRequired": true}`).
