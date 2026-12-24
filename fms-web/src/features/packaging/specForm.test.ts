import { describe, expect, it } from "vitest";
import { LAYOUT_FAMILIES } from "../flatprint/layouts";
import { BRAND_LAYOUT, contentToForm, emptyForm, flavorsOf, formToContent, isVolumeBrand, type SpecForm } from "./specForm";
import type { SpecContent } from "./types";

// Copy of PackagingFixtures.LOKA_CONTENT in the backend tests.
const LOKA: SpecContent = {
  brand: "LOKA", layout_family: "BATIK_WHITE_GROUND_V1", flavor_code: "ORIGINAL",
  "2_flavor_recipe": {
    flavor_name: { id: "Original", en: "Original" },
    ingredients_text: { id: "Singkong, **kelapa**, garam", en: "Cassava, **coconut**, salt" },
    allergens_bold: { id: ["Kelapa"], en: ["Coconut"] },
    nutrition: { serving_size: "30 g", rows: [{ label: { id: "Energi total", en: "Total energy" }, per_100: "500 kkal", per_serving: "150 kkal", akg_pct: "8%" }] },
  },
  "3_pack_size": { size_code: "30g", net_weight_display: "30 g", servings_per_pack: 1 },
  "4_market_region": {
    languages: ["id"],
    regulatory: { sni_standard_back: "SNI 01-4305-1996", bpom_qr_payload: "https://example.test/bpom" },
    handling_icons: ["RESEAL", "DRY_PLACE"],
    consumer_care: { id: "Hubungi kami", en: "Call us" },
    importer: null, product_of: null,
  },
};

const VERSION = { effectiveFrom: "2026-12-23", sample: false };

/** The required keys the backend's shape check insists on. */
function shapeErrors(c: SpecContent): string[] {
  const out: string[] = [];
  for (const key of ["brand", "layout_family", "flavor_code", "2_flavor_recipe", "3_pack_size", "4_market_region"] as const) if (!c[key]) out.push(key);
  const pack = c["3_pack_size"];
  const volume = c.brand === "TEYA";
  if (!pack.size_code?.trim()) out.push("size_code");
  if (!(volume ? pack.net_volume_display : pack.net_weight_display)?.trim()) out.push("net display");
  if (volume ? "net_weight_display" in pack : "net_volume_display" in pack) out.push("wrong net display");
  if (!Number.isInteger(pack.servings_per_pack) || pack.servings_per_pack < 1) out.push("servings");
  const langs = c["4_market_region"].languages;
  if (langs.length < 1 || langs.length > 2) out.push("languages");
  return out;
}

const filled = (brand: SpecForm["brand"], market: string): SpecForm => ({
  ...emptyForm(market), brand, flavorCode: flavorsOf(brand)[0].code, sizeCode: "1", netDisplay: "1 x", servings: "2",
});

describe("spec form", () => {
  it("has a layout for every brand and nothing else", () => {
    expect(Object.values(BRAND_LAYOUT).sort()).toEqual([...LAYOUT_FAMILIES].sort());
    expect(isVolumeBrand("TEYA")).toBe(true);
    expect(isVolumeBrand("LOKA")).toBe(false);
  });

  it("offers only flavors that have a plate", () => {
    expect(flavorsOf("LOKA").map((f) => f.code)).toEqual(["ORIGINAL", "JAGUNG_BAKAR", "RENDANG", "KERAK_TELOR", "DAUN_JERUK"]);
  });

  it("round trips the Loka content", () => {
    expect(formToContent(contentToForm(LOKA, VERSION), "DOMESTIC_ID")).toEqual(LOKA);
  });

  it("keeps the Domestic marks and drops importer and product_of", () => {
    const c = formToContent({ ...contentToForm(LOKA, VERSION), importer: "X", productOf: "Y" }, "DOMESTIC_ID");
    expect(c["4_market_region"].regulatory).toEqual({ sni_standard_back: "SNI 01-4305-1996", bpom_qr_payload: "https://example.test/bpom" });
    expect(c["4_market_region"].importer).toBeNull();
    expect(c["4_market_region"].product_of).toBeNull();
  });

  it("sends null Domestic marks for Export even when the form still holds text", () => {
    const c = formToContent({ ...contentToForm(LOKA, VERSION), importer: "Imp", productOf: "Product of Indonesia" }, "EXPORT_SG");
    expect(c["4_market_region"].regulatory).toEqual({ sni_standard_back: null, bpom_qr_payload: null });
    expect(c["4_market_region"].importer).toBe("Imp");
    expect(c["4_market_region"].product_of).toBe("Product of Indonesia");
  });

  it("omits blank optional strings, splits allergens and numbers the servings", () => {
    const form: SpecForm = {
      ...filled("LOKA", "DOMESTIC_ID"), flavorNameId: "Asli", flavorNameEn: "  ", allergensId: "Kelapa, Susu ", allergensEn: "", servings: "2",
      rows: [{ labelId: "Energi", labelEn: "", per100: "", perServing: "10", akgPct: "" }, { labelId: "", labelEn: "", per100: "", perServing: "", akgPct: "" }],
    };
    const c = formToContent(form, "DOMESTIC_ID");
    expect(c["2_flavor_recipe"].flavor_name).toEqual({ id: "Asli" });
    expect(c["2_flavor_recipe"].allergens_bold).toEqual({ id: ["Kelapa", "Susu"], en: [] });
    expect(c["2_flavor_recipe"].nutrition?.rows).toEqual([{ label: { id: "Energi" }, per_serving: "10" }]);
    expect(c["3_pack_size"].servings_per_pack).toBe(2);
    expect(c["4_market_region"].regulatory).toEqual({ sni_standard_back: null, bpom_qr_payload: null });
  });

  it("uses the volume display for Teya and the weight display for the others", () => {
    expect(formToContent(filled("TEYA", "DOMESTIC_ID"), "DOMESTIC_ID")["3_pack_size"]).toEqual({ size_code: "1", net_volume_display: "1 x", servings_per_pack: 2 });
    for (const brand of ["LOKA", "VELO"] as const) {
      expect(formToContent(filled(brand, "DOMESTIC_ID"), "DOMESTIC_ID")["3_pack_size"]).toEqual({ size_code: "1", net_weight_display: "1 x", servings_per_pack: 2 });
    }
  });

  it("keeps the language order and starts each market in its language", () => {
    expect(emptyForm("DOMESTIC_ID").languages).toEqual(["id"]);
    expect(emptyForm("EXPORT_SG").languages).toEqual(["en"]);
    expect(formToContent({ ...filled("LOKA", "EXPORT_SG"), languages: ["en", "id"] }, "EXPORT_SG")["4_market_region"].languages).toEqual(["en", "id"]);
  });

  it("always produces a shape the server accepts", () => {
    for (const brand of ["VELO", "LOKA", "TEYA"] as const) {
      for (const market of ["DOMESTIC_ID", "EXPORT_SG"]) expect(shapeErrors(formToContent(filled(brand, market), market))).toEqual([]);
    }
  });
});

describe("allergens with a comma inside brackets", () => {
  it("stay one allergen through an edit", () => {
    const form = { ...emptyForm("DOMESTIC_ID"), allergensId: "Susu (sapi, kambing), Kacang" };
    expect(formToContent(form, "DOMESTIC_ID")["2_flavor_recipe"].allergens_bold?.id).toEqual(["Susu (sapi, kambing)", "Kacang"]);
  });
});
