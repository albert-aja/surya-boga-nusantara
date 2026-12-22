import { PLATES } from "../plates";
import type { Brand, FlatPrintPayload, Market, NutritionRow } from "../types";

/** Everything here is sample data for the layout lab. Nothing is a real regulatory value. */

export const SAMPLE_PLANTS: Record<string, { plant_code: string; name: string; address_lines: string[]; halal_cert_id: string }> = {
  TNG: { plant_code: "TNG", name: "PT Surya Boga Nusantara", address_lines: ["Sample Industrial Estate", "Tangerang 15710, Indonesia"], halal_cert_id: "SAMPLE-HALAL-TNG" },
  NGW: { plant_code: "NGW", name: "PT Surya Boga Nusantara", address_lines: ["Sample Industrial Estate", "Ngawi 63281, Indonesia"], halal_cert_id: "SAMPLE-HALAL-NGW" },
  SMK: { plant_code: "SMK", name: "PT Surya Boga Nusantara", address_lines: ["Sample Industrial Estate", "Sei Mangkei 21183, Indonesia"], halal_cert_id: "SAMPLE-HALAL-SMK" },
  BJM: { plant_code: "BJM", name: "PT Surya Boga Nusantara", address_lines: ["Sample Industrial Estate", "Banjarmasin 70111, Indonesia"], halal_cert_id: "SAMPLE-HALAL-BJM" },
  MKS: { plant_code: "MKS", name: "PT Surya Boga Nusantara", address_lines: ["Sample Industrial Estate", "Makassar 90242, Indonesia"], halal_cert_id: "SAMPLE-HALAL-MKS" },
};

interface SampleSize { code: string; display: string; servings: number; serving: string }

/** Pack sizes and servings from the coordinate maps. */
export const SAMPLE_SIZES: Record<Brand, SampleSize[]> = {
  VELO: [
    { code: "25g", display: "25 g", servings: 1, serving: "25 g" },
    { code: "65g", display: "65 g", servings: 2, serving: "32.5 g" },
    { code: "160g", display: "160 g", servings: 5, serving: "32 g" },
  ],
  LOKA: [
    { code: "30g", display: "30 g", servings: 1, serving: "30 g" },
    { code: "60g", display: "60 g", servings: 2, serving: "30 g" },
    { code: "180g", display: "180 g", servings: 6, serving: "30 g" },
  ],
  TEYA: [
    { code: "250mL", display: "250 mL", servings: 1, serving: "250 mL" },
    { code: "450mL", display: "450 mL", servings: 2, serving: "225 mL" },
    { code: "1.5L", display: "1.5 L", servings: 6, serving: "250 mL" },
  ],
};

const NAMES: Record<string, string> = {
  CHEESE: "Cheese", SALT_PEPPER: "Salt & Pepper", SEAWEED: "Seaweed", BBQ: "BBQ",
  ORIGINAL: "Original", JAGUNG_BAKAR: "Jagung Bakar", RENDANG: "Rendang", KERAK_TELOR: "Kerak Telor", DAUN_JERUK: "Daun Jeruk",
  JASMINE_ORIGINAL: "Jasmine Original", UNSWEETENED_JASMINE: "Unsweetened Jasmine", HONEY_LEMON: "Honey Lemon", LYCHEE: "Lychee", APPLE_TEA: "Apple Tea",
};

/** The flavors that have plates, in manifest order. */
export const SAMPLE_FLAVORS: Record<Brand, { code: string; name: string }[]> = {
  VELO: [], LOKA: [], TEYA: [],
};
for (const p of PLATES) SAMPLE_FLAVORS[p.brand].push({ code: p.flavor_code, name: NAMES[p.flavor_code] ?? p.flavor_code });

const SNI: Record<Brand, string> = { VELO: "SNI 4031:2018", LOKA: "SNI 01-4305-1996", TEYA: "SNI 3143:2025" };
const BRAND_DIGIT: Record<Brand, string> = { VELO: "1", LOKA: "2", TEYA: "3" };

function withCheck(base12: string): string {
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(base12[i]) * (i % 2 === 0 ? 1 : 3);
  return base12 + String((10 - (sum % 10)) % 10);
}

/** A valid EAN-13, unique per brand, flavor and size. */
export function sampleGtin(brand: Brand, flavorIndex: number, sizeIndex: number): string {
  return withCheck(`899${BRAND_DIGIT[brand]}${String(flavorIndex).padStart(2, "0")}${sizeIndex}00000`);
}

const NUTRITION: NutritionRow[] = [
  { label: { id: "Energi total", en: "Total energy" }, per_100: "500 kkal", per_serving: "150 kkal", akg_pct: "8%" },
  { label: { id: "Lemak total", en: "Total fat" }, per_100: "27 g", per_serving: "8 g", akg_pct: "12%" },
  { label: { id: "Karbohidrat total", en: "Total carbohydrate" }, per_100: "57 g", per_serving: "17 g", akg_pct: "5%" },
  { label: { id: "Protein", en: "Protein" }, per_100: "3 g", per_serving: "1 g", akg_pct: "2%" },
  { label: { id: "Gula", en: "Sugars" }, per_100: "2 g", per_serving: "0.5 g", akg_pct: "—" },
  { label: { id: "Garam (Natrium)", en: "Salt (Sodium)" }, per_100: "370 mg", per_serving: "110 mg", akg_pct: "7%" },
];

export function buildSamplePayload(o: {
  brand: Brand;
  flavorCode: string;
  sizeCode: string;
  market: Market;
  plantCode: string;
  kodeProduksi?: string;
  bestBefore?: string;
}): FlatPrintPayload {
  const plate = PLATES.find((p) => p.brand === o.brand && p.flavor_code === o.flavorCode);
  const flavorIndex = SAMPLE_FLAVORS[o.brand].findIndex((f) => f.code === o.flavorCode);
  const sizeIndex = SAMPLE_SIZES[o.brand].findIndex((s) => s.code === o.sizeCode);
  const plant = Object.hasOwn(SAMPLE_PLANTS, o.plantCode) ? SAMPLE_PLANTS[o.plantCode] : undefined;
  if (!plate || flavorIndex < 0) throw new Error(`Unknown flavor ${o.brand}/${o.flavorCode}`);
  if (sizeIndex < 0) throw new Error(`Unknown size ${o.brand}/${o.sizeCode}`);
  if (!plant) throw new Error(`Unknown plant ${o.plantCode}`);

  const size = SAMPLE_SIZES[o.brand][sizeIndex];
  const flavor = SAMPLE_FLAVORS[o.brand][flavorIndex];
  const domestic = o.market === "DOMESTIC_ID";
  const volume = o.brand === "TEYA";
  return {
    spec_status: "DRAFT",
    sample: true,
    brand: o.brand,
    layout_family: plate.layout_family,
    flavor_code: o.flavorCode,
    market: o.market,
    gtin: sampleGtin(o.brand, flavorIndex, sizeIndex),
    "1_plant": {
      plant_code: plant.plant_code,
      name: plant.name,
      address_lines: plant.address_lines,
      halal_cert_id: plant.halal_cert_id,
      shared_line_allergens: { id: "susu, kedelai, dan gandum", en: "milk, soy, and wheat" },
    },
    "2_flavor_recipe": {
      flavor_name: { id: flavor.name, en: flavor.name },
      ingredients_text: {
        id: `SAMPLE: bahan contoh ${flavor.name}, **Kelapa** contoh, garam, penguat rasa.`,
        en: `SAMPLE: sample ingredients for ${flavor.name}, **coconut** sample, salt, flavour enhancer.`,
      },
      allergens_bold: { id: ["Kelapa"], en: ["Coconut"] },
      nutrition: { serving_size: size.serving, rows: NUTRITION },
    },
    "3_pack_size": {
      size_code: size.code,
      ...(volume ? { net_volume_display: size.display } : { net_weight_display: size.display }),
      servings_per_pack: size.servings,
    },
    "4_market_region": {
      languages: domestic ? ["id"] : ["en"],
      regulatory: domestic
        ? { show_halal_front: true, bpom_md: "BPOM RI MD 000000000000", sni_standard_back: SNI[o.brand], bpom_qr_payload: "https://example.test/bpom-sample/000000000000" }
        : { show_halal_front: true, bpom_md: null, sni_standard_back: null, bpom_qr_payload: null },
      handling_icons: volume ? ["SHAKE", "COLD", "BIN"] : ["RESEAL", "DRY_PLACE", "BIN"],
      consumer_care: { id: "Layanan konsumen: contoh@example.test", en: "Consumer care: sample@example.test" },
      importer: domestic ? null : "Sample Importer Pte Ltd, Singapore",
      product_of: domestic ? null : "Product of Indonesia",
    },
    "5_live_overprint": { kode_produksi: o.kodeProduksi ?? `${plant.plant_code} 21DEC26 SAMPLE`, best_before: o.bestBefore ?? "21 JUN 2027" },
  };
}
