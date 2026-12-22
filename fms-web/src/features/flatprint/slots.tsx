import { lazy, Suspense, useEffect, useRef, type ReactNode } from "react";
import { ean13, isDomestic, pickLang, QR_MAX_CHARS } from "./format";
import { HANDLING_LABELS } from "./handlingLabels";
import NutritionTable from "./NutritionTable";
import { slotMissing } from "./slotRules";
import { segmentMarkup } from "./textMarkup";
import type { FlatPrintPayload, Lang, Mode, SlotDef, SlotKind } from "./types";
import { useFitText } from "./useFitText";

const Ean13Bars = lazy(() => import("./Ean13Bars"));
const QrMatrix = lazy(() => import("./QrMatrix"));

/** Starting text size of each slot kind in container-width percent; the fit step shrinks it from here. */
const BASE: Record<SlotKind, number> = {
  halal_badge: 2.6, bpom_md: 2.4, net_weight: 3.6, net_volume: 3.6, nutrition: 2.4, handling_care: 2, ingredients: 2.2,
  manufacturer: 2, inkjet: 2.6, scan_strip: 2, ingredients_mfg: 2, barcode_sni: 1.6, bpom_qr: 1.6,
};

const T = {
  ingredients: { id: "Komposisi", en: "Ingredients" },
  contains: { id: "Mengandung", en: "Contains" },
  producedBy: { id: "Diproduksi oleh", en: "Produced by" },
  sharedLine: { id: "Diproduksi pada lini yang juga memproses", en: "Produced on a line that also processes" },
} satisfies Record<string, Record<Lang, string>>;

function Ingredients({ p }: { p: FlatPrintPayload }) {
  const region = p["4_market_region"];
  const recipe = p["2_flavor_recipe"];
  return (
    <>
      {pickLang(recipe.ingredients_text, region.languages).map(({ lang, text }) => (
        <div key={lang}>
          <strong>{T.ingredients[lang]}:</strong>{" "}
          {segmentMarkup(text).map((seg, i) => (seg.bold ? <strong key={i}>{seg.text}</strong> : <span key={i}>{seg.text}</span>))}
          {(recipe.allergens_bold[lang] ?? []).length > 0 && (
            <div>
              <strong>{`${T.contains[lang]}: ${(recipe.allergens_bold[lang] ?? []).join(", ")}`}</strong>
            </div>
          )}
          {p["1_plant"].shared_line_allergens[lang] && <div>{`${T.sharedLine[lang]} ${p["1_plant"].shared_line_allergens[lang]}.`}</div>}
        </div>
      ))}
    </>
  );
}

function Manufacturer({ p }: { p: FlatPrintPayload }) {
  const region = p["4_market_region"];
  const lang: Lang = region.languages[0] ?? "id";
  const plant = p["1_plant"];
  return (
    <div>
      <div><strong>{T.producedBy[lang]}:</strong></div>
      <div>{plant.name}</div>
      {plant.address_lines.map((line) => <div key={line}>{line}</div>)}
      {!isDomestic(p.market) && region.importer && (
        <div><strong>Imported &amp; Distributed by</strong> {region.importer}</div>
      )}
      {!isDomestic(p.market) && region.product_of && <div>{region.product_of}</div>}
    </div>
  );
}

function Handling({ p }: { p: FlatPrintPayload }) {
  const region = p["4_market_region"];
  return (
    <div>
      {region.handling_icons.map((code) =>
        Object.hasOwn(HANDLING_LABELS, code)
          ? pickLang(HANDLING_LABELS[code], region.languages).map(({ lang, text }) => <div key={`${code}-${lang}`}>{text}</div>)
          : <div key={code}>{code}</div>,
      )}
      {pickLang(region.consumer_care, region.languages).map(({ lang, text }) => <div key={`care-${lang}`}>{text}</div>)}
    </div>
  );
}

function Ean({ p }: { p: FlatPrintPayload }) {
  const check = ean13(p.gtin);
  if (!check.ok) return <div className="fp-error">GTIN not EAN-13</div>;
  return <Suspense fallback={null}><Ean13Bars digits={check.digits} /></Suspense>;
}

function Qr({ p }: { p: FlatPrintPayload }) {
  const payload = p["4_market_region"].regulatory.bpom_qr_payload;
  if (!isDomestic(p.market) || !payload) return null;
  if (payload.length > QR_MAX_CHARS) return <div className="fp-error">QR payload too long</div>;
  return <Suspense fallback={null}><QrMatrix payload={payload} /></Suspense>;
}

function Body({ slot, p, mode }: { slot: SlotDef; p: FlatPrintPayload; mode: Mode }) {
  const reg = p["4_market_region"].regulatory;
  const pack = p["3_pack_size"];
  const domestic = isDomestic(p.market);
  const sni = domestic && reg.sni_standard_back ? <span>{reg.sni_standard_back}</span> : null;
  switch (slot.bind) {
    case "halal_badge":
      // Placeholder badge: the official Halal emblem is a later asset.
      return <div className="fp-halal"><strong>HALAL</strong>{p["1_plant"].halal_cert_id && <div>{`Halal Cert. ${p["1_plant"].halal_cert_id}`}</div>}</div>;
    case "bpom_md":
      return reg.bpom_md ? <span>{reg.bpom_md}</span> : null;
    case "net_weight":
      return pack.net_weight_display ? <span>{pack.net_weight_display}</span> : null;
    case "net_volume":
      return pack.net_volume_display ? <span>{pack.net_volume_display}</span> : null;
    case "nutrition":
      return <NutritionTable payload={p} />;
    case "handling_care":
      return <Handling p={p} />;
    case "ingredients":
      return <Ingredients p={p} />;
    case "manufacturer":
      return <Manufacturer p={p} />;
    case "ingredients_mfg":
      return <><Ingredients p={p} /><Manufacturer p={p} /><Handling p={p} /></>;
    case "inkjet":
      return mode === "proof" ? (
        <div>
          <div>KODE PRODUKSI</div>
          <div>{p["5_live_overprint"].kode_produksi}</div>
          <div>BEST BEFORE</div>
          <div>{p["5_live_overprint"].best_before}</div>
        </div>
      ) : null;
    case "scan_strip":
      return <div className="fp-scan"><div>{sni}</div><Ean p={p} /><Qr p={p} /></div>;
    case "barcode_sni":
      return <div className="fp-scan"><Ean p={p} /><div>{sni}</div></div>;
    case "bpom_qr":
      return <Qr p={p} />;
  }
}

export interface SlotViewProps {
  slot: SlotDef;
  payload: FlatPrintPayload;
  mode: Mode;
  /** 1 for the dual pouches, smaller for the wide wrap, so printed text height is similar. */
  scale: number;
  showGuides: boolean;
  onOverflow: (slotId: string, overflow: boolean) => void;
}

/** One slot box: positioned in percent, text fitted to the box, with MISSING notes for absent data. */
export default function SlotView({ slot, payload, mode, scale, showGuides, onOverflow }: SlotViewProps) {
  const ref = useRef<HTMLDivElement>(null);
  const base = BASE[slot.bind] * scale;
  const { size, overflow } = useFitText(ref, { start: base, floor: base * 0.55, step: base * 0.03, deps: [payload, mode] });
  useEffect(() => onOverflow(slot.id, overflow), [onOverflow, slot.id, overflow]);
  // A slot that leaves the label (other brand, Export, plant mismatch) must not leave its overflow warning behind.
  useEffect(() => () => onOverflow(slot.id, false), [onOverflow, slot.id]);
  const missing = slotMissing(slot, payload, mode);
  const notes: ReactNode = missing.map((m) => <div key={m} className="fp-missing">{`MISSING: ${m}`}</div>);
  return (
    <div
      ref={ref}
      data-slot-id={slot.id}
      className={`fp-slot fp-slot-${slot.bind}${slot.backing ? " fp-backed" : ""}${showGuides ? " fp-guide" : ""}${overflow ? " fp-overflow" : ""}`}
      style={{ left: `${slot.x}%`, top: `${slot.y}%`, width: `${slot.w}%`, height: `${slot.h}%`, fontSize: `${size.toFixed(2)}cqw` }}
    >
      {showGuides && <span className="fp-guide-id">{slot.id}</span>}
      <Body slot={slot} p={payload} mode={mode} />
      {notes}
    </div>
  );
}
