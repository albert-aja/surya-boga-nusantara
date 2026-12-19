# PT Surya Boga Nusantara — Master Packaging Coordinate Maps (All Brands)

Source: pasted by the user on 2026-12-19. Single source of truth for all **Hybrid Flat Print Compositor** slot maps (`x%, y%, w%, h%`), plate aspect ratios, and JSON bindings across the portfolio. All templates share the same 5-layer JSON contract (`1_plant`, `2_flavor_recipe`, `3_pack_size`, `4_market_region`, `5_live_overprint`), the `<FlatPrintPreview />` renderer, and the Match Gate (`PACKAGING_MATCH_VERIFIED` / `PACKAGING_MISMATCH_BLOCK`).

The layout JSON files in `fms-web` must reproduce these tables exactly (a test pins each slot).

---

## Template Registry Overview

| Brand | Product Category | Template ID | Plate Geometry | Plate Path Pattern | SNI Reference (Domestic `ID`) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Velo** | Potato Chips | `POP_ART_POUCH_V1` | Dual `3:4` (Front + Back) | `assets/plates/velo/{flavor}_{front\|back}_blank.png` | `SNI 4031:2018` |
| **Loka** | Cassava Chips | `BATIK_WHITE_GROUND_V1` | Dual `3:4` (Front + Back) | `assets/plates/loka/{flavor}_{front\|back}_blank.png` | `SNI 01-4305-1996` |
| **Teya** | RTD Bottled Tea | `WRAP_LABEL_PET_V1` | Single `21:9` Continuous Wrap | `assets/plates/teya/{flavor}_wrap_blank.png` | `SNI 3143:2025` |

Note (2026-12-19): the plate files actually live in `assets/products/flat-print/{brand}/` as `.jpeg` (see the design doc, "Plates").

---

## 1. Velo Potato Chips — `POP_ART_POUCH_V1` (Dual `3:4` Plates)
* **Flavors (4):** Cheese (Cheddar Orange/Yellow), Salt & Pepper (Brushed Silver/Charcoal), Seaweed (Emerald/Forest Green), BBQ (Crimson/Burnt Orange).
* **Sizes (3):** `25 g` (1 serving), `65 g` (2 servings), `160 g` (5 servings).
* **Layout Notes:** Front bottom-center holds the static `"THIN & CRISPY | SUPER CRUNCHY"` pill, so Halal/BPOM sit cleanly in the cleared bottom-left zone and Net Wt. sits in the cleared bottom-right zone. Back panel uses two symmetrical pure-white rounded-rectangle columns (`10%–43%` left, `57%–90%` right; `17%–85%` vertical) separated by a `48%–52%` vertical center fin-seal strip, with the mini brand header occupying the top of the left column (`17%–38%`).

| Panel | Slot ID | Position (`x`, `y`, `w`, `h`) | Bound JSON Source |
| :--- | :--- | :--- | :--- |
| **Front** | `front_halal_badge` | `8%, 81%, 11%, 10%` | `4_market_region.regulatory.show_halal_front` |
| **Front** | `front_bpom_md` | `7%, 92%, 23%, 3%` | `4_market_region.regulatory.bpom_md` *(hidden on Export)* |
| **Front** | `front_net_wt` | `75%, 86%, 18%, 8%` | `3_pack_size.net_weight_display` (`25 g` / `65 g` / `160 g`) |
| **Back Left** | `back_nutrition_table` | `12%, 40%, 29%, 30%` | `2_flavor_recipe.nutrition` + `3_pack_size.servings_per_pack` |
| **Back Left** | `back_handling_care` | `12%, 72%, 29%, 11%` | `4_market_region.handling_icons` + `consumer_care` |
| **Back Right** | `back_ingredients` | `59%, 20%, 29%, 26%` | `2_flavor_recipe.ingredients_text[lang]` + `allergens_bold` |
| **Back Right** | `back_manufacturer` | `59%, 48%, 29%, 9%` | `1_plant` (single producing plant address; + importer on Export) |
| **Back Right** | `back_inkjet_box` | `59%, 59%, 29%, 10%` | `5_live_overprint` (`proof` stamped vs. `press` blank box) |
| **Back Right** | `back_scan_strip` | `59%, 71%, 29%, 12%` | `sni_standard_back` (`SNI 4031:2018`) + vector `ean13_barcode` + `bpom_qr` |

---

## 2. Loka Cassava Chips — `BATIK_WHITE_GROUND_V1` (Dual `3:4` Plates)
* **Flavors (5 — Updated Shelf Palette):** Original (Deep Royal Navy `#1B365D` & Gold), Jagung Bakar (Sunny Sweet-Corn Yellow `#F9D423` & Honey Gold), Rendang (Deep Padang Maroon `#6E1D26` & Gold), Kerak Telor (Earthy Dark Brown `#4A2E1B` & Gold), Daun Jeruk (Botanical Forest Green `#1B5E3A` & Gold).
* **Sizes (3):** `30 g` (1 serving), `60 g` (2 servings), `180 g` (6 servings).
* **Layout Notes:** Mirrored diagonal Parang & Kawung batik corners connect front-to-back across vertical edges. Front bottom-left overlays Halal + BPOM RI MD over a crisp white backing; front bottom-right is plain pure white for Net Wt. Back panel has a `48%–52%` vertical fin-seal divider with open pure-white interior columns.

| Panel | Slot ID | Position (`x`, `y`, `w`, `h`) | Bound JSON Source |
| :--- | :--- | :--- | :--- |
| **Front** | `front_halal_badge` | `6%, 86%, 8%, 9%` | `4_market_region.regulatory.show_halal_front` |
| **Front** | `front_bpom_md` | `16%, 92%, 35%, 4%` | `4_market_region.regulatory.bpom_md` *(hidden on Export)* |
| **Front** | `front_net_wt` | `72%, 91%, 22%, 5%` | `3_pack_size.net_weight_display` (`30 g` / `60 g` / `180 g`) |
| **Back Left** | `back_nutrition_table` | `9%, 41%, 36%, 35%` | `2_flavor_recipe.nutrition` + `3_pack_size.servings_per_pack` |
| **Back Left** | `back_handling_care` | `9%, 78%, 36%, 14%` | `4_market_region.handling_icons` + `consumer_care` |
| **Back Right** | `back_ingredients` | `55%, 41%, 36%, 20%` | `2_flavor_recipe.ingredients_text[lang]` + `allergens_bold` |
| **Back Right** | `back_manufacturer` | `55%, 62%, 36%, 7%` | `1_plant` (single producing plant address; + importer on Export) |
| **Back Right** | `back_inkjet_box` | `55%, 70%, 36%, 9%` | `5_live_overprint` (`proof` stamped vs. `press` blank box) |
| **Back Right** | `back_scan_strip` | `55%, 82%, 36%, 9%` | `sni_standard_back` (`SNI 01-4305-1996`) + vector `ean13_barcode` + `bpom_qr` |

---

## 3. Teya Real Brewed Tea — `WRAP_LABEL_PET_V1` (Single `21:9` Wrap Plate)
* **Flavors (5 — Matte Pastel Grounds):** Jasmine Original (Warm Tea-Cream `#F2E6D0` / Gold `#C49A45`), Unsweetened Jasmine (Pale Sage `#E3EEE4` / Sage `#7F9A7B`), Honey Lemon (Pastel Lemon `#FBF0BE` / Citrus `#DFAD22`), Lychee (Pale Blush-Pink `#F6E2EC` / Dusty Rose `#C8737E`), Apple Tea (Pastel Coral-Red `#F2C5BE` / Crimson `#A42D31`).
* **Sizes (3):** `250 mL` (1 serving), `450 mL` (2 servings), `1.5 L` (6 servings).
* **Layout Notes:** Single continuous horizontal wrap (`[Left Back | Center Front Hero | Right Back]`). Pure-white knockout boxes are baked into the pastel master plates for the Nutrition Table, Inkjet Window, Barcode + SNI, and BPOM QR to preserve 100% scanner and inline printer contrast.

| Zone | Slot ID | Position (`x`, `y`, `w`, `h`) | Bound JSON Source |
| :--- | :--- | :--- | :--- |
| **Left Back Panel** | `wrap_nutrition_table` | `4.5%, 31.5%, 20.5%, 59.5%` | `2_flavor_recipe.nutrition` + `3_pack_size.servings_per_pack` *(white knockout box)* |
| **Center Front Panel** | `wrap_front_halal` | `38.0%, 79.0%, 5.5%, 14.0%` | `4_market_region.regulatory.show_halal_front` |
| **Center Front Panel** | `wrap_front_bpom_md` | `44.0%, 87.0%, 16.0%, 6.0%` | `4_market_region.regulatory.bpom_md` *(hidden on Export)* |
| **Center Front Panel** | `wrap_front_net_vol` | `60.0%, 80.0%, 13.0%, 12.0%` | `3_pack_size.net_volume_display` (`250 mL` / `450 mL` / `1.5 L`) |
| **Right Back Panel** | `wrap_ingredients_mfg` | `76.5%, 8.0%, 19.0%, 52.0%` | `2_flavor_recipe.ingredients_text[lang]` + `1_plant` + handling icons & consumer care |
| **Right Back Panel** | `wrap_inkjet_box` | `76.7%, 64.0%, 18.8%, 13.3%` | `5_live_overprint` (`proof` stamped vs. `press` blank white knockout window) |
| **Right Back Panel** | `wrap_barcode_sni` | `76.7%, 80.0%, 11.8%, 14.5%` | `sni_standard_back` (`SNI 3143:2025`) + vector `ean13_barcode` *(bottom-left white knockout)* |
| **Right Back Panel** | `wrap_bpom_qr` | `89.3%, 80.0%, 6.2%, 14.5%` | `bpom_qr` *(Domestic only; bottom-right white knockout)* |

---

## Global Rules Across All Templates
1. **No Front/Back Duplication:** Never repeat the Halal emblem, `BPOM RI MD` text, or `SURYA BOGA NUSANTARA` corporate logo on back panels.
2. **Export Override (e.g., `SG`):** Hide `bpom_md`, `bpom_qr`, and `sni_standard_back`; switch nutrition tables to `Per 100 g / 100 mL + Per Serving`; inject `Imported & Distributed by` and `"Product of Indonesia"`.
3. **Deterministic Vectors Only:** Generate all `ean13_barcode` bars and `bpom_qr` matrices via code (`bwip-js` / `JsBarcode` / SVG `qrcode`), never rasterized AI graphics.
4. **Proof vs. Press Mode:** `mode="proof"` renders live `Kode Produksi` & `Best Before` inside the inkjet slot; `mode="press"` leaves the inkjet slot pure white for inline factory coding.
