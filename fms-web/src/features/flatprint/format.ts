import { isValidGtin } from "../../lib/gtin";
import type { Lang, Localized, Market } from "./types";

/** The longest QR payload the preview will encode. */
export const QR_MAX_CHARS = 300;

export function isDomestic(market: Market): boolean {
  return market === "DOMESTIC_ID";
}

/** Retail packs carry EAN-13: exactly 13 digits and a valid check digit. */
export function ean13(
  gtin: string | null,
): { ok: true; digits: string } | { ok: false; reason: "MISSING" | "NOT_13" | "BAD_CHECK" } {
  if (!gtin) return { ok: false, reason: "MISSING" };
  if (!/^\d{13}$/.test(gtin)) return { ok: false, reason: "NOT_13" };
  return isValidGtin(gtin) ? { ok: true, digits: gtin } : { ok: false, reason: "BAD_CHECK" };
}

export type NutritionColumn = "per_100" | "per_serving" | "akg_pct";

/** Domestic labels show per serving and % AKG; export labels show per 100 g/mL and per serving. */
export function nutritionColumns(market: Market): NutritionColumn[] {
  return isDomestic(market) ? ["per_serving", "akg_pct"] : ["per_100", "per_serving"];
}

/** The texts of a localized value in the order of `languages`, skipping languages it lacks. */
export function pickLang(text: Localized, languages: Lang[]): { lang: Lang; text: string }[] {
  return languages.flatMap((lang) => (text[lang] ? [{ lang, text: text[lang] as string }] : []));
}
