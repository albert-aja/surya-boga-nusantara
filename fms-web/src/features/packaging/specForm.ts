import { PLATES } from "../flatprint/plates";
import type { Brand, Lang, Localized } from "../flatprint/types";
import type { SpecContent } from "./types";

export const BRAND_LAYOUT: Record<Brand, string> = { VELO: "POP_ART_POUCH_V1", LOKA: "BATIK_WHITE_GROUND_V1", TEYA: "WRAP_LABEL_PET_V1" };

/** Teya is bottled: it prints a volume where the others print a weight. */
export const isVolumeBrand = (brand: Brand) => brand === "TEYA";

/** Only flavors with a plate: a spec without art cannot be previewed or printed. */
export const flavorsOf = (brand: Brand): { code: string }[] => PLATES.filter((p) => p.brand === brand).map((p) => ({ code: p.flavor_code }));

/** The server validator's character limits; used as input maxLength so a draft never fails its shape check. */
export const formLimits = { short: 20, name: 100, text: 2000, qr: 300 } as const;

export interface FormRow { labelId: string; labelEn: string; per100: string; perServing: string; akgPct: string }

export interface SpecForm {
  brand: Brand; flavorCode: string;
  flavorNameId: string; flavorNameEn: string; ingredientsId: string; ingredientsEn: string; allergensId: string; allergensEn: string;
  servingSize: string; rows: FormRow[];
  sizeCode: string; netDisplay: string; servings: string;
  languages: Lang[]; sni: string; qr: string; handling: string[]; careId: string; careEn: string; importer: string; productOf: string;
  effectiveFrom: string; sample: boolean;
}

export const emptyRow = (): FormRow => ({ labelId: "", labelEn: "", per100: "", perServing: "", akgPct: "" });

function today(): string {
  const d = new Date();
  const two = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}`;
}

export function emptyForm(market: string): SpecForm {
  return {
    brand: "LOKA", flavorCode: flavorsOf("LOKA")[0].code,
    flavorNameId: "", flavorNameEn: "", ingredientsId: "", ingredientsEn: "", allergensId: "", allergensEn: "",
    servingSize: "", rows: [emptyRow()], sizeCode: "", netDisplay: "", servings: "1",
    languages: [market === "DOMESTIC_ID" ? "id" : "en"], sni: "", qr: "", handling: [], careId: "", careEn: "", importer: "", productOf: "",
    effectiveFrom: today(), sample: false,
  };
}

export function contentToForm(c: SpecContent, version: { effectiveFrom: string; sample: boolean }): SpecForm {
  const brand = c.brand as Brand;
  const recipe = c["2_flavor_recipe"];
  const pack = c["3_pack_size"];
  const market = c["4_market_region"];
  const rows = (recipe.nutrition?.rows ?? []).map((r) => ({
    labelId: r.label?.id ?? "", labelEn: r.label?.en ?? "", per100: r.per_100 ?? "", perServing: r.per_serving ?? "", akgPct: r.akg_pct ?? "",
  }));
  return {
    brand, flavorCode: c.flavor_code,
    flavorNameId: recipe.flavor_name?.id ?? "", flavorNameEn: recipe.flavor_name?.en ?? "",
    ingredientsId: recipe.ingredients_text?.id ?? "", ingredientsEn: recipe.ingredients_text?.en ?? "",
    allergensId: (recipe.allergens_bold?.id ?? []).join(", "), allergensEn: (recipe.allergens_bold?.en ?? []).join(", "),
    servingSize: recipe.nutrition?.serving_size ?? "", rows: rows.length ? rows : [emptyRow()],
    sizeCode: pack.size_code, netDisplay: (isVolumeBrand(brand) ? pack.net_volume_display : pack.net_weight_display) ?? "",
    servings: String(pack.servings_per_pack),
    languages: [...market.languages], sni: market.regulatory?.sni_standard_back ?? "", qr: market.regulatory?.bpom_qr_payload ?? "",
    handling: [...(market.handling_icons ?? [])], careId: market.consumer_care?.id ?? "", careEn: market.consumer_care?.en ?? "",
    importer: market.importer ?? "", productOf: market.product_of ?? "",
    effectiveFrom: version.effectiveFrom, sample: version.sample,
  };
}

const text = (s: string): string | undefined => s.trim() || undefined;
const orNull = (s: string): string | null => s.trim() || null;

function localized(id: string, en: string): Localized {
  const out: Localized = {};
  if (id.trim()) out.id = id.trim();
  if (en.trim()) out.en = en.trim();
  return out;
}

// A comma inside brackets belongs to the allergen name: "Susu (sapi, kambing)" is one.
const list = (s: string) => s.split(/,(?![^()]*\))/).map((a) => a.trim()).filter(Boolean);

/** Drops blank optional values from an object. */
function defined<T extends object>(o: T): T {
  return Object.fromEntries(Object.entries(o).filter(([, v]) => v !== undefined)) as T;
}

/** Turns the form into the spec content. An Export market never carries the Domestic-only marks, whatever the form holds. */
export function formToContent(f: SpecForm, market: string): SpecContent {
  const domestic = market === "DOMESTIC_ID";
  const rows = f.rows
    .filter((r) => [r.labelId, r.labelEn, r.per100, r.perServing, r.akgPct].some((v) => v.trim()))
    .map((r) => defined({ label: localized(r.labelId, r.labelEn), per_100: text(r.per100), per_serving: text(r.perServing), akg_pct: text(r.akgPct) }));
  const net = f.netDisplay.trim();
  return {
    brand: f.brand,
    layout_family: BRAND_LAYOUT[f.brand],
    flavor_code: f.flavorCode,
    "2_flavor_recipe": {
      flavor_name: localized(f.flavorNameId, f.flavorNameEn),
      ingredients_text: localized(f.ingredientsId, f.ingredientsEn),
      allergens_bold: { id: list(f.allergensId), en: list(f.allergensEn) },
      nutrition: defined({ serving_size: text(f.servingSize), rows }),
    },
    "3_pack_size": {
      size_code: f.sizeCode.trim(),
      ...(isVolumeBrand(f.brand) ? { net_volume_display: net } : { net_weight_display: net }),
      servings_per_pack: Number(f.servings),
    },
    "4_market_region": {
      languages: [...f.languages],
      regulatory: { sni_standard_back: domestic ? orNull(f.sni) : null, bpom_qr_payload: domestic ? orNull(f.qr) : null },
      handling_icons: [...f.handling],
      consumer_care: localized(f.careId, f.careEn),
      importer: domestic ? null : orNull(f.importer),
      product_of: domestic ? null : orNull(f.productOf),
    },
  };
}

export const MARKETS = [{ code: "DOMESTIC_ID", label: "Domestic ID" }, { code: "EXPORT_SG", label: "Export SG" }] as const;
export const marketLabel = (code: string) => MARKETS.find((m) => m.code === code)?.label ?? code;
