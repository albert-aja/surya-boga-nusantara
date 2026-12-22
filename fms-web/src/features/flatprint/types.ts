export type Brand = "VELO" | "LOKA" | "TEYA";
export type Lang = "id" | "en";
export type Market = "DOMESTIC_ID" | `EXPORT_${string}`;
export type Mode = "proof" | "press";
export type Localized = Partial<Record<Lang, string>>;

/** What a slot shows. Each kind maps to one drawing component. */
export type SlotKind =
  | "halal_badge" | "bpom_md" | "net_weight" | "net_volume" | "nutrition" | "handling_care"
  | "ingredients" | "manufacturer" | "inkjet" | "scan_strip" | "ingredients_mfg" | "barcode_sni" | "bpom_qr";

/** A slot box in percent of its panel, from the coordinate maps. */
export interface SlotDef {
  id: string;
  panel: "front" | "back" | "wrap";
  x: number;
  y: number;
  w: number;
  h: number;
  bind: SlotKind;
  domesticOnly?: boolean;
  /** Draws a white box under the slot, for marks the plate leaves on a patterned ground. */
  backing?: "white";
}

export interface LayoutConfig {
  layout_family: string;
  version: number;
  brand: Brand;
  geometry: { kind: "dual" | "wrap"; aspect: "3:4" | "21:9" };
  slots: SlotDef[];
}

/** Values are printed as entered (lab values); the web never computes nutrition. */
export interface NutritionRow {
  label: Localized;
  per_100?: string;
  per_serving?: string;
  akg_pct?: string;
}

/** The 5-layer packaging payload. Layer keys and inner snake_case names follow the coordinate maps. */
export interface FlatPrintPayload {
  spec_status: "DRAFT" | "ACTIVE";
  sample: boolean;
  brand: Brand;
  layout_family: string;
  flavor_code: string;
  market: Market;
  gtin: string | null;
  "1_plant": { plant_code: string; name: string; address_lines: string[]; halal_cert_id: string | null; shared_line_allergens: Localized };
  "2_flavor_recipe": {
    flavor_name: Localized;
    ingredients_text: Localized;
    allergens_bold: Partial<Record<Lang, string[]>>;
    nutrition: { serving_size: string; rows: NutritionRow[] };
  };
  "3_pack_size": { size_code: string; net_weight_display?: string; net_volume_display?: string; servings_per_pack: number };
  "4_market_region": {
    languages: Lang[];
    regulatory: { show_halal_front: boolean; bpom_md: string | null; sni_standard_back: string | null; bpom_qr_payload: string | null };
    handling_icons: string[];
    consumer_care: Localized;
    importer: string | null;
    product_of: string | null;
  };
  "5_live_overprint": { kode_produksi: string; best_before: string };
}

export type WarningCode =
  | "OVERFLOW" | "MISSING_FIELD" | "GTIN_NOT_EAN13" | "PLANT_CODE_MISMATCH" | "UNKNOWN_HANDLING_CODE" | "QR_PAYLOAD_TOO_LONG";

export interface PreviewWarning {
  slotId: string;
  code: WarningCode;
  detail?: string;
}
