import { describe, expect, it } from "vitest";
import { isValidGtin } from "../../lib/gtin";
import { ean13, isDomestic, nutritionColumns, pickLang, QR_MAX_CHARS } from "./format";
import { HANDLING_LABELS } from "./handlingLabels";

/** Appends the GS1 mod-10 check digit to a 12-digit base. */
function withCheck(base12: string): string {
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(base12[i]) * (i % 2 === 0 ? 1 : 3);
  return base12 + String((10 - (sum % 10)) % 10);
}

describe("ean13", () => {
  const good = withCheck("899123456789");

  it("accepts 13 digits with a valid check digit", () => {
    expect(isValidGtin(good)).toBe(true);
    expect(ean13(good)).toEqual({ ok: true, digits: good });
  });

  it("refuses a missing gtin", () => {
    expect(ean13(null)).toEqual({ ok: false, reason: "MISSING" });
    expect(ean13("")).toEqual({ ok: false, reason: "MISSING" });
  });

  it("refuses 12 and 14 digits and non-digits", () => {
    expect(ean13(good.slice(0, 12))).toEqual({ ok: false, reason: "NOT_13" });
    expect(ean13("0" + good)).toEqual({ ok: false, reason: "NOT_13" });
    expect(ean13("89912345678AB")).toEqual({ ok: false, reason: "NOT_13" });
  });

  it("refuses a wrong check digit", () => {
    const bad = good.slice(0, 12) + String((Number(good[12]) + 1) % 10);
    expect(ean13(bad)).toEqual({ ok: false, reason: "BAD_CHECK" });
  });
});

describe("market helpers", () => {
  it("knows domestic from export", () => {
    expect(isDomestic("DOMESTIC_ID")).toBe(true);
    expect(isDomestic("EXPORT_SG")).toBe(false);
  });

  it("chooses nutrition columns by market", () => {
    expect(nutritionColumns("DOMESTIC_ID")).toEqual(["per_serving", "akg_pct"]);
    expect(nutritionColumns("EXPORT_SG")).toEqual(["per_100", "per_serving"]);
  });

  it("picks languages in the order given and skips missing ones", () => {
    expect(pickLang({ id: "a", en: "b" }, ["en", "id"])).toEqual([{ lang: "en", text: "b" }, { lang: "id", text: "a" }]);
    expect(pickLang({ en: "b" }, ["id", "en"])).toEqual([{ lang: "en", text: "b" }]);
    expect(pickLang({}, ["id"])).toEqual([]);
  });

  it("limits a QR payload to 300 characters", () => {
    expect(QR_MAX_CHARS).toBe(300);
  });
});

describe("handling labels", () => {
  it("has plain text in both languages for each known code", () => {
    for (const code of ["RESEAL", "DRY_PLACE", "BIN", "COLD", "SHAKE"]) {
      expect(HANDLING_LABELS[code]?.id, code).toBeTruthy();
      expect(HANDLING_LABELS[code]?.en, code).toBeTruthy();
      expect(HANDLING_LABELS[code]?.id).not.toMatch(/[<>]/);
    }
  });
});
