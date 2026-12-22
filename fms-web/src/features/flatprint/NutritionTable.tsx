import { nutritionColumns, pickLang, type NutritionColumn } from "./format";
import type { FlatPrintPayload, Lang } from "./types";

const HEADERS: Record<Exclude<NutritionColumn, "per_100">, Record<Lang, string>> = {
  per_serving: { id: "Per Sajian", en: "Per Serving" },
  akg_pct: { id: "%AKG", en: "%DV" },
};

/** The nutrition panel as entered; the columns follow the market (domestic: per serving + %AKG, export: per 100 + per serving). */
export default function NutritionTable({ payload }: { payload: FlatPrintPayload }) {
  const region = payload["4_market_region"];
  const lang: Lang = region.languages[0] ?? "id";
  const { serving_size, rows } = payload["2_flavor_recipe"].nutrition;
  const per100 = payload["3_pack_size"].net_volume_display ? "Per 100 mL" : "Per 100 g";
  const columns = nutritionColumns(payload.market);
  const servings = payload["3_pack_size"].servings_per_pack;
  return (
    <div className="fp-nutrition">
      <div>
        <strong>{lang === "id" ? "Informasi Nilai Gizi" : "Nutrition Facts"}</strong>
      </div>
      <div>{lang === "id" ? `Takaran saji ${serving_size}` : `Serving size ${serving_size}`}</div>
      <div>{lang === "id" ? `Jumlah sajian per kemasan ${servings}` : `Servings per pack ${servings}`}</div>
      {rows.length > 0 && (
        <table>
          <thead>
            <tr>
              <th />
              {columns.map((c) => (
                <th key={c}>{c === "per_100" ? per100 : HEADERS[c][lang]}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row, i) => (
              <tr key={i}>
                <td>{pickLang(row.label, [lang, lang === "id" ? "en" : "id"])[0]?.text ?? "—"}</td>
                {columns.map((c) => (
                  <td key={c}>{row[c] ?? "—"}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
