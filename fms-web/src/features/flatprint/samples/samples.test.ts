import { describe, expect, it } from "vitest";
import { ean13 } from "../format";
import { getLayout } from "../layouts";
import { PLATES, getPlate } from "../plates";
import { computeWarnings } from "../slotRules";
import type { Brand, Market } from "../types";
import { buildSamplePayload, SAMPLE_FLAVORS, SAMPLE_PLANTS, SAMPLE_SIZES, sampleGtin } from "./samples";

const BRANDS: Brand[] = ["VELO", "LOKA", "TEYA"];
const MARKETS: Market[] = ["DOMESTIC_ID", "EXPORT_SG"];

describe("sample data", () => {
  it("has exactly the manifest's flavors for each brand", () => {
    for (const brand of BRANDS) {
      expect(SAMPLE_FLAVORS[brand].map((f) => f.code).sort(), brand).toEqual(PLATES.filter((p) => p.brand === brand).map((p) => p.flavor_code).sort());
    }
  });

  it("has the five plants and the sizes from the coordinate maps", () => {
    expect(Object.keys(SAMPLE_PLANTS).sort()).toEqual(["BJM", "MKS", "NGW", "SMK", "TNG"]);
    expect(SAMPLE_SIZES.VELO.map((s) => [s.display, s.servings])).toEqual([["25 g", 1], ["65 g", 2], ["160 g", 5]]);
    expect(SAMPLE_SIZES.LOKA.map((s) => [s.display, s.servings])).toEqual([["30 g", 1], ["60 g", 2], ["180 g", 6]]);
    expect(SAMPLE_SIZES.TEYA.map((s) => [s.display, s.servings])).toEqual([["250 mL", 1], ["450 mL", 2], ["1.5 L", 6]]);
  });

  it("gives every flavor and size its own valid EAN-13", () => {
    const seen = new Set<string>();
    for (const brand of BRANDS) {
      SAMPLE_FLAVORS[brand].forEach((_, f) => SAMPLE_SIZES[brand].forEach((_, s) => {
        const gtin = sampleGtin(brand, f, s);
        expect(ean13(gtin).ok, gtin).toBe(true);
        expect(seen.has(gtin), gtin).toBe(false);
        seen.add(gtin);
      }));
    }
    expect(seen.size).toBe(14 * 3);
  });

  it("builds a marked, complete payload for every combination", () => {
    for (const brand of BRANDS) {
      for (const flavor of SAMPLE_FLAVORS[brand]) {
        for (const size of SAMPLE_SIZES[brand]) {
          for (const market of MARKETS) {
            for (const plantCode of Object.keys(SAMPLE_PLANTS)) {
              const p = buildSamplePayload({ brand, flavorCode: flavor.code, sizeCode: size.code, market, plantCode });
              const id = `${brand}/${flavor.code}/${size.code}/${market}/${plantCode}`;
              expect(p.sample, id).toBe(true);
              expect(p.spec_status, id).toBe("DRAFT");
              expect(p.layout_family, id).toBe(getPlate(brand, flavor.code)!.layout_family);
              expect(p["1_plant"].plant_code, id).toBe(plantCode);
              expect(computeWarnings(getLayout(p.layout_family)!, p, "proof", plantCode), id).toEqual([]);
              if (market === "EXPORT_SG") {
                const reg = p["4_market_region"];
                expect([reg.regulatory.bpom_md, reg.regulatory.sni_standard_back, reg.regulatory.bpom_qr_payload], id).toEqual([null, null, null]);
                expect(reg.importer, id).toBeTruthy();
              } else {
                expect(p["4_market_region"].regulatory.bpom_md, id).toBeTruthy();
              }
            }
          }
        }
      }
    }
  });

  it("uses the volume display for Teya and the weight display for the chips", () => {
    expect(buildSamplePayload({ brand: "TEYA", flavorCode: "LYCHEE", sizeCode: "450mL", market: "DOMESTIC_ID", plantCode: "TNG" })["3_pack_size"]).toMatchObject({ net_volume_display: "450 mL", servings_per_pack: 2 });
    expect(buildSamplePayload({ brand: "VELO", flavorCode: "CHEESE", sizeCode: "65g", market: "DOMESTIC_ID", plantCode: "TNG" })["3_pack_size"]).toMatchObject({ net_weight_display: "65 g", servings_per_pack: 2 });
  });

  it("refuses an unknown flavor, size or plant", () => {
    const base = { brand: "LOKA" as Brand, flavorCode: "ORIGINAL", sizeCode: "30g", market: "DOMESTIC_ID" as Market, plantCode: "TNG" };
    expect(() => buildSamplePayload({ ...base, flavorCode: "NOPE" })).toThrow();
    expect(() => buildSamplePayload({ ...base, sizeCode: "1kg" })).toThrow();
    expect(() => buildSamplePayload({ ...base, plantCode: "XXX" })).toThrow();
  });
});
