import { ean13, isDomestic, QR_MAX_CHARS } from "./format";
import { HANDLING_LABELS } from "./handlingLabels";
import type { FlatPrintPayload, LayoutConfig, Mode, PreviewWarning, SlotDef } from "./types";

const MANUFACTURER_BINDS = new Set(["manufacturer", "ingredients_mfg"]);
const SCAN_BINDS = new Set(["scan_strip", "barcode_sni"]);

/** True when the plant the caller expects is not the plant on the label. */
export function plantMismatch(p: FlatPrintPayload, expectedPlantCode?: string): boolean {
  return expectedPlantCode !== undefined && expectedPlantCode !== p["1_plant"].plant_code;
}

/** Whether the slot is drawn at all. Domestic-only marks are never drawn on Export, whatever the payload carries. */
export function slotDrawn(slot: SlotDef, p: FlatPrintPayload): boolean {
  if (slot.domesticOnly && !isDomestic(p.market)) return false;
  if (slot.bind === "halal_badge" && !p["4_market_region"].regulatory.show_halal_front) return false;
  return true;
}

export function isManufacturerSlot(slot: SlotDef): boolean {
  return MANUFACTURER_BINDS.has(slot.bind);
}

/** Field names the slot needs and the payload lacks. */
export function slotMissing(slot: SlotDef, p: FlatPrintPayload, mode: Mode): string[] {
  const domestic = isDomestic(p.market);
  const reg = p["4_market_region"].regulatory;
  const region = p["4_market_region"];
  const missing: string[] = [];
  switch (slot.bind) {
    case "halal_badge":
      if (!p["1_plant"].halal_cert_id) missing.push("halal_cert_id");
      break;
    case "bpom_md":
      if (!reg.bpom_md) missing.push("bpom_md");
      break;
    case "net_weight":
      if (!p["3_pack_size"].net_weight_display) missing.push("net_weight_display");
      break;
    case "net_volume":
      if (!p["3_pack_size"].net_volume_display) missing.push("net_volume_display");
      break;
    case "nutrition":
      if (p["2_flavor_recipe"].nutrition.rows.length === 0) missing.push("nutrition");
      break;
    case "handling_care":
      break;
    case "inkjet":
      if (mode === "proof") {
        if (!p["5_live_overprint"].kode_produksi) missing.push("kode_produksi");
        if (!p["5_live_overprint"].best_before) missing.push("best_before");
      }
      break;
    case "bpom_qr":
      if (!reg.bpom_qr_payload) missing.push("bpom_qr_payload");
      break;
    default:
      break;
  }
  if (slot.bind === "ingredients" || slot.bind === "ingredients_mfg") {
    for (const lang of region.languages) {
      if (!p["2_flavor_recipe"].ingredients_text[lang]) missing.push(`ingredients_text.${lang}`);
    }
  }
  if (slot.bind === "handling_care" || slot.bind === "ingredients_mfg") {
    if (region.handling_icons.length === 0) missing.push("handling_icons");
  }
  if (isManufacturerSlot(slot)) {
    if (p["1_plant"].address_lines.length === 0) missing.push("address_lines");
    if (!domestic && !region.importer) missing.push("importer");
    if (!domestic && !region.product_of) missing.push("product_of");
  }
  if (domestic && SCAN_BINDS.has(slot.bind)) {
    if (!reg.sni_standard_back) missing.push("sni_standard_back");
    if (slot.bind === "scan_strip" && !reg.bpom_qr_payload) missing.push("bpom_qr_payload");
  }
  return missing;
}

/** Everything about the label that can be known without measuring the screen. */
export function computeWarnings(layout: LayoutConfig, p: FlatPrintPayload, mode: Mode, expectedPlantCode?: string): PreviewWarning[] {
  const out: PreviewWarning[] = [];
  const domestic = isDomestic(p.market);
  for (const slot of layout.slots) {
    if (!slotDrawn(slot, p)) continue;
    if (isManufacturerSlot(slot) && plantMismatch(p, expectedPlantCode)) {
      out.push({ slotId: slot.id, code: "PLANT_CODE_MISMATCH", detail: `expected ${expectedPlantCode}, label has ${p["1_plant"].plant_code}` });
      continue;
    }
    for (const field of slotMissing(slot, p, mode)) out.push({ slotId: slot.id, code: "MISSING_FIELD", detail: field });
    if (SCAN_BINDS.has(slot.bind)) {
      const check = ean13(p.gtin);
      if (!check.ok) out.push({ slotId: slot.id, code: "GTIN_NOT_EAN13", detail: check.reason });
    }
    const qr = p["4_market_region"].regulatory.bpom_qr_payload;
    if (domestic && qr && qr.length > QR_MAX_CHARS && (slot.bind === "scan_strip" || slot.bind === "bpom_qr")) {
      out.push({ slotId: slot.id, code: "QR_PAYLOAD_TOO_LONG", detail: `${qr.length} characters` });
    }
    if (slot.bind === "handling_care" || slot.bind === "ingredients_mfg") {
      for (const code of p["4_market_region"].handling_icons) {
        if (!Object.hasOwn(HANDLING_LABELS, code)) out.push({ slotId: slot.id, code: "UNKNOWN_HANDLING_CODE", detail: code });
      }
    }
  }
  return out;
}
