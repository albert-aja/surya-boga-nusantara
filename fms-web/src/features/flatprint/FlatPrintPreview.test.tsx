import { render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import FlatPrintPreview from "./FlatPrintPreview";
import type { FlatPrintPayload, PreviewWarning } from "./types";

function withCheck(base12: string): string {
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(base12[i]) * (i % 2 === 0 ? 1 : 3);
  return base12 + String((10 - (sum % 10)) % 10);
}
const GOOD_GTIN = withCheck("899123456789");

/** A complete Loka / Original / Domestic payload; tests override what they need. */
function payload(o: Partial<FlatPrintPayload> = {}): FlatPrintPayload {
  return {
    spec_status: "ACTIVE",
    sample: false,
    brand: "LOKA",
    layout_family: "BATIK_WHITE_GROUND_V1",
    flavor_code: "ORIGINAL",
    market: "DOMESTIC_ID",
    gtin: GOOD_GTIN,
    "1_plant": {
      plant_code: "TNG",
      name: "PT Surya Boga Nusantara",
      address_lines: ["Jl. Contoh No. 1", "Tangerang 15710"],
      halal_cert_id: "ID000TEST0001",
      shared_line_allergens: { id: "susu dan kedelai", en: "milk and soy" },
    },
    "2_flavor_recipe": {
      flavor_name: { id: "Original", en: "Original" },
      ingredients_text: { id: "Singkong (68%), **Kelapa** sawit, garam", en: "Cassava (68%), **Coconut**, salt" },
      allergens_bold: { id: ["Kelapa"], en: ["Coconut"] },
      nutrition: {
        serving_size: "30 g",
        rows: [
          { label: { id: "Energi total", en: "Total energy" }, per_100: "500 kkal", per_serving: "150 kkal", akg_pct: "8%" },
          { label: { id: "Lemak total", en: "Total fat" }, per_100: "27 g", per_serving: "8 g", akg_pct: "12%" },
        ],
      },
    },
    "3_pack_size": { size_code: "30g", net_weight_display: "30 g", servings_per_pack: 1 },
    "4_market_region": {
      languages: ["id"],
      regulatory: {
        show_halal_front: true,
        bpom_md: "BPOM RI MD 000000000000",
        sni_standard_back: "SNI 01-4305-1996",
        bpom_qr_payload: "https://example.test/bpom/000000000000",
      },
      handling_icons: ["RESEAL", "DRY_PLACE"],
      consumer_care: { id: "Hubungi layanan konsumen", en: "Call consumer care" },
      importer: null,
      product_of: null,
    },
    "5_live_overprint": { kode_produksi: "TNG 21DEC26 L1", best_before: "21 JUN 2027" },
    ...o,
  };
}

/** The same pack for Export, still carrying the domestic values on purpose. */
function exportPayload(): FlatPrintPayload {
  const base = payload();
  return payload({
    market: "EXPORT_SG",
    "4_market_region": { ...base["4_market_region"], languages: ["en"], importer: "Sample Importer Pte Ltd, Singapore", product_of: "Product of Indonesia" },
  });
}

function teyaPayload(): FlatPrintPayload {
  return payload({
    brand: "TEYA", layout_family: "WRAP_LABEL_PET_V1", flavor_code: "LYCHEE",
    "3_pack_size": { size_code: "250mL", net_volume_display: "250 mL", servings_per_pack: 1 },
  });
}

/** The barcodes load in a lazy chunk; the first load can take longer than the default wait on a busy machine. */
const bars = (id: string) => screen.findByTestId(id, undefined, { timeout: 5000 });

const slot = (container: HTMLElement, id: string) => container.querySelector(`[data-slot-id="${id}"]`) as HTMLElement | null;

afterEach(() => {
  delete (HTMLElement.prototype as unknown as Record<string, unknown>).scrollHeight;
  delete (HTMLElement.prototype as unknown as Record<string, unknown>).clientHeight;
});

describe("FlatPrintPreview", () => {
  it("stamps the inkjet window in proof mode and leaves it blank in press mode", () => {
    const { container, rerender } = render(<FlatPrintPreview payload={payload()} mode="proof" />);
    expect(within(slot(container, "back_inkjet_box")!).getByText(/KODE PRODUKSI/)).toBeInTheDocument();
    expect(screen.getByText("TNG 21DEC26 L1")).toBeInTheDocument();
    expect(screen.getByText(/BEST BEFORE/)).toBeInTheDocument();
    rerender(<FlatPrintPreview payload={payload()} mode="press" />);
    expect(slot(container, "back_inkjet_box")).not.toBeNull();
    expect(slot(container, "back_inkjet_box")).toBeEmptyDOMElement();
    expect(screen.queryByText("TNG 21DEC26 L1")).not.toBeInTheDocument();
  });

  it("drops every domestic mark on Export even when the payload still carries them", async () => {
    const { container } = render(<FlatPrintPreview payload={exportPayload()} mode="proof" />);
    expect(screen.queryByText(/BPOM RI MD/)).not.toBeInTheDocument();
    expect(screen.queryByText(/SNI/)).not.toBeInTheDocument();
    expect(container.querySelector('[data-testid="qr-svg"]')).toBeNull();
    expect(slot(container, "front_bpom_md")).toBeNull();
    expect(await bars("ean13-svg")).toBeInTheDocument();
    expect(screen.queryByTestId("qr-svg")).not.toBeInTheDocument();
    expect(screen.getByText("Product of Indonesia")).toBeInTheDocument();
    expect(screen.getByText(/Imported & Distributed by/)).toBeInTheDocument();
    expect(screen.getByText(/Per 100/)).toBeInTheDocument();
  });

  it("shows the domestic marks and per-serving columns on Domestic", async () => {
    render(<FlatPrintPreview payload={payload()} mode="proof" />);
    expect(screen.getByText("BPOM RI MD 000000000000")).toBeInTheDocument();
    expect(screen.getByText("SNI 01-4305-1996")).toBeInTheDocument();
    expect(await bars("qr-svg")).toBeInTheDocument();
    expect(await bars("ean13-svg")).toBeInTheDocument();
    expect(screen.getByText("Per Sajian")).toBeInTheDocument();
    expect(screen.getByText("%AKG")).toBeInTheDocument();
    expect(screen.queryByText(/Per 100/)).not.toBeInTheDocument();
  });

  it("draws one panel for the Teya wrap and two for the pouches", () => {
    const wrap = render(
      <FlatPrintPreview
        payload={payload({ brand: "TEYA", layout_family: "WRAP_LABEL_PET_V1", flavor_code: "LYCHEE", "3_pack_size": { size_code: "250mL", net_volume_display: "250 mL", servings_per_pack: 1 } })}
        mode="proof"
      />,
    );
    expect(wrap.container.querySelectorAll(".fp-panel")).toHaveLength(1);
    expect(slot(wrap.container, "wrap_bpom_qr")).not.toBeNull();
    expect(screen.getByText("250 mL")).toBeInTheDocument();
    wrap.unmount();
    const pouch = render(<FlatPrintPreview payload={payload({ brand: "VELO", layout_family: "POP_ART_POUCH_V1", flavor_code: "CHEESE" })} mode="proof" />);
    expect(pouch.container.querySelectorAll(".fp-panel")).toHaveLength(2);
  });

  it("shows the draft and sample marks in both modes", () => {
    const { rerender } = render(<FlatPrintPreview payload={payload({ spec_status: "DRAFT", sample: true })} mode="press" />);
    expect(screen.getAllByText("DRAFT — NOT FOR PRESS").length).toBeGreaterThan(0);
    expect(screen.getAllByText("SAMPLE DATA").length).toBeGreaterThan(0);
    rerender(<FlatPrintPreview payload={payload({ spec_status: "DRAFT", sample: true })} mode="proof" />);
    expect(screen.getAllByText("DRAFT — NOT FOR PRESS").length).toBeGreaterThan(0);
    rerender(<FlatPrintPreview payload={payload()} mode="proof" />);
    expect(screen.queryByText("DRAFT — NOT FOR PRESS")).not.toBeInTheDocument();
    expect(screen.queryByText("SAMPLE DATA")).not.toBeInTheDocument();
  });

  it("outlines every slot and shows its id when guides are on", () => {
    const { rerender } = render(<FlatPrintPreview payload={payload()} mode="proof" />);
    expect(screen.queryByText("back_scan_strip")).not.toBeInTheDocument();
    rerender(<FlatPrintPreview payload={payload()} mode="proof" showGuides />);
    expect(screen.getByText("back_scan_strip")).toBeInTheDocument();
    expect(screen.getByText("front_net_wt")).toBeInTheDocument();
  });

  it("shows an error and no bars for a GTIN that is not EAN-13", () => {
    const onWarnings = vi.fn();
    render(<FlatPrintPreview payload={payload({ gtin: "0" + GOOD_GTIN })} mode="proof" onWarnings={onWarnings} />);
    expect(screen.getByText("GTIN not EAN-13")).toBeInTheDocument();
    expect(screen.queryByTestId("ean13-svg")).not.toBeInTheDocument();
    const warnings = onWarnings.mock.calls.at(-1)![0] as PreviewWarning[];
    expect(warnings).toContainEqual(expect.objectContaining({ code: "GTIN_NOT_EAN13", slotId: "back_scan_strip" }));
  });

  it("shows MISSING and warns when optional data is absent", () => {
    const onWarnings = vi.fn();
    const base = payload();
    const missing = payload({
      "4_market_region": { ...base["4_market_region"], regulatory: { ...base["4_market_region"].regulatory, bpom_md: null } },
      "2_flavor_recipe": { ...base["2_flavor_recipe"], nutrition: { serving_size: "30 g", rows: [] } },
    });
    const { container } = render(<FlatPrintPreview payload={missing} mode="proof" onWarnings={onWarnings} />);
    expect(within(slot(container, "front_bpom_md")!).getByText(/MISSING/)).toBeInTheDocument();
    expect(within(slot(container, "back_nutrition_table")!).getByText(/MISSING/)).toBeInTheDocument();
    const w = onWarnings.mock.calls.at(-1)![0] as PreviewWarning[];
    expect(w).toContainEqual(expect.objectContaining({ code: "MISSING_FIELD", slotId: "front_bpom_md" }));
    expect(w).toContainEqual(expect.objectContaining({ code: "MISSING_FIELD", slotId: "back_nutrition_table" }));
  });

  it("warns when an Export pack has no importer", () => {
    const onWarnings = vi.fn();
    const e = exportPayload();
    render(<FlatPrintPreview payload={{ ...e, "4_market_region": { ...e["4_market_region"], importer: null } }} mode="proof" onWarnings={onWarnings} />);
    const w = onWarnings.mock.calls.at(-1)![0] as PreviewWarning[];
    expect(w).toContainEqual(expect.objectContaining({ code: "MISSING_FIELD", slotId: "back_manufacturer", detail: "importer" }));
  });

  it("warns about an unknown handling code and shows the code", () => {
    const onWarnings = vi.fn();
    const base = payload();
    render(<FlatPrintPreview payload={{ ...base, "4_market_region": { ...base["4_market_region"], handling_icons: ["WAT"] } }} mode="proof" onWarnings={onWarnings} />);
    expect(screen.getByText("WAT")).toBeInTheDocument();
    const w = onWarnings.mock.calls.at(-1)![0] as PreviewWarning[];
    expect(w).toContainEqual(expect.objectContaining({ code: "UNKNOWN_HANDLING_CODE", slotId: "back_handling_care", detail: "WAT" }));
  });

  it("shrinks text to the floor and reports overflow when it never fits", async () => {
    const normal = render(<FlatPrintPreview payload={payload()} mode="proof" />);
    const startSize = parseFloat(slot(normal.container, "back_ingredients")!.style.fontSize);
    normal.unmount();

    Object.defineProperty(HTMLElement.prototype, "scrollHeight", { configurable: true, get: () => 1000 });
    Object.defineProperty(HTMLElement.prototype, "clientHeight", { configurable: true, get: () => 10 });
    const onWarnings = vi.fn();
    const { container } = render(<FlatPrintPreview payload={payload()} mode="proof" onWarnings={onWarnings} />);
    await waitFor(() => {
      const w = onWarnings.mock.calls.at(-1)?.[0] as PreviewWarning[] | undefined;
      expect(w).toContainEqual(expect.objectContaining({ code: "OVERFLOW", slotId: "back_ingredients" }));
    });
    const size = parseFloat(slot(container, "back_ingredients")!.style.fontSize);
    expect(size / startSize).toBeCloseTo(0.55, 1);
    expect(slot(container, "back_ingredients")).toHaveClass("fp-overflow");
  });

  it("blocks the manufacturer block when the plant is not the expected one", () => {
    const onWarnings = vi.fn();
    const { container } = render(<FlatPrintPreview payload={payload()} mode="proof" expectedPlantCode="NGW" onWarnings={onWarnings} />);
    expect(screen.getByRole("alert")).toHaveTextContent(/NGW/);
    expect(screen.queryByText("Tangerang 15710")).not.toBeInTheDocument();
    expect(slot(container, "back_manufacturer")).toBeNull();
    const w = onWarnings.mock.calls.at(-1)![0] as PreviewWarning[];
    expect(w).toContainEqual(expect.objectContaining({ code: "PLANT_CODE_MISMATCH" }));
  });

  it("draws the manufacturer when the plant matches", () => {
    render(<FlatPrintPreview payload={payload()} mode="proof" expectedPlantCode="TNG" />);
    expect(screen.getByText("Tangerang 15710")).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("shows an error for an unknown layout family or a missing plate", () => {
    const { rerender } = render(<FlatPrintPreview payload={payload({ layout_family: "NOPE" })} mode="proof" />);
    expect(screen.getByRole("alert")).toHaveTextContent(/NOPE/);
    rerender(<FlatPrintPreview payload={payload({ flavor_code: "NO_SUCH_FLAVOR" })} mode="proof" />);
    expect(screen.getByRole("alert")).toHaveTextContent(/NO_SUCH_FLAVOR/);
  });

  it("makes allergens bold and never shows the raw marker", () => {
    render(<FlatPrintPreview payload={payload()} mode="proof" />);
    expect(screen.getByText(/Mengandung: Kelapa/).closest("strong")).not.toBeNull();
    expect(screen.getByText("Kelapa", { selector: "strong" })).toBeInTheDocument();
    expect(document.body.textContent).not.toContain("**");
  });

  it("draws a white backing under the Loka marks that sit over the batik, and nowhere else", () => {
    const loka = render(<FlatPrintPreview payload={payload()} mode="proof" />);
    expect(slot(loka.container, "front_halal_badge")).toHaveClass("fp-backed");
    expect(slot(loka.container, "front_bpom_md")).toHaveClass("fp-backed");
    expect(slot(loka.container, "back_scan_strip")).toHaveClass("fp-backed");
    expect(slot(loka.container, "front_net_wt")).not.toHaveClass("fp-backed");
    loka.unmount();
    const velo = render(<FlatPrintPreview payload={payload({ brand: "VELO", layout_family: "POP_ART_POUCH_V1", flavor_code: "CHEESE" })} mode="proof" />);
    expect(slot(velo.container, "front_halal_badge")).not.toHaveClass("fp-backed");
  });

  it("forgets the overflow of a slot that is no longer on the label", async () => {
    Object.defineProperty(HTMLElement.prototype, "scrollHeight", { configurable: true, get: () => 1000 });
    Object.defineProperty(HTMLElement.prototype, "clientHeight", { configurable: true, get: () => 10 });
    const onWarnings = vi.fn();
    const { rerender } = render(<FlatPrintPreview payload={payload()} mode="proof" onWarnings={onWarnings} />);
    await waitFor(() => {
      const w = onWarnings.mock.calls.at(-1)?.[0] as PreviewWarning[] | undefined;
      expect(w).toContainEqual(expect.objectContaining({ code: "OVERFLOW", slotId: "back_ingredients" }));
    });
    rerender(<FlatPrintPreview payload={teyaPayload()} mode="proof" onWarnings={onWarnings} />);
    await waitFor(() => {
      const w = onWarnings.mock.calls.at(-1)?.[0] as PreviewWarning[];
      expect(w.some((x) => x.slotId === "wrap_ingredients_mfg" && x.code === "OVERFLOW")).toBe(true);
      expect(w.filter((x) => x.slotId.startsWith("back_") || x.slotId.startsWith("front_"))).toEqual([]);
    });
  });

  it("checks the handling text inside the Teya combined slot too", () => {
    const base = teyaPayload();
    const unknown = vi.fn();
    const { unmount } = render(<FlatPrintPreview payload={{ ...base, "4_market_region": { ...base["4_market_region"], handling_icons: ["WAT"] } }} mode="proof" onWarnings={unknown} />);
    expect(unknown.mock.calls.at(-1)![0]).toContainEqual(expect.objectContaining({ code: "UNKNOWN_HANDLING_CODE", slotId: "wrap_ingredients_mfg", detail: "WAT" }));
    unmount();
    const none = vi.fn();
    render(<FlatPrintPreview payload={{ ...base, "4_market_region": { ...base["4_market_region"], handling_icons: [] } }} mode="proof" onWarnings={none} />);
    expect(none.mock.calls.at(-1)![0]).toContainEqual(expect.objectContaining({ code: "MISSING_FIELD", slotId: "wrap_ingredients_mfg", detail: "handling_icons" }));
  });

  it("flags each declared language that has no ingredients text", () => {
    const base = payload();
    const onWarnings = vi.fn();
    const { container } = render(
      <FlatPrintPreview payload={{ ...base, "4_market_region": { ...base["4_market_region"], languages: ["id", "en"] }, "2_flavor_recipe": { ...base["2_flavor_recipe"], ingredients_text: { id: "Singkong" } } }} mode="proof" onWarnings={onWarnings} />,
    );
    expect(onWarnings.mock.calls.at(-1)![0]).toContainEqual(expect.objectContaining({ code: "MISSING_FIELD", slotId: "back_ingredients", detail: "ingredients_text.en" }));
    expect(within(slot(container, "back_ingredients")!).getByText("MISSING: ingredients_text.en")).toBeInTheDocument();
  });

  it("refuses a QR payload over 300 characters", async () => {
    const base = payload();
    const onWarnings = vi.fn();
    render(<FlatPrintPreview payload={{ ...base, "4_market_region": { ...base["4_market_region"], regulatory: { ...base["4_market_region"].regulatory, bpom_qr_payload: "x".repeat(301) } } }} mode="proof" onWarnings={onWarnings} />);
    expect(screen.getByText("QR payload too long")).toBeInTheDocument();
    expect(await bars("ean13-svg")).toBeInTheDocument();
    expect(screen.queryByTestId("qr-svg")).not.toBeInTheDocument();
    expect(onWarnings.mock.calls.at(-1)![0]).toContainEqual(expect.objectContaining({ code: "QR_PAYLOAD_TOO_LONG", slotId: "back_scan_strip" }));
  });

  it("drops every domestic mark on the Teya wrap for Export, even when the payload carries them", async () => {
    const base = teyaPayload();
    const { container } = render(<FlatPrintPreview payload={{ ...base, market: "EXPORT_SG", "4_market_region": { ...base["4_market_region"], languages: ["en"], importer: "Sample Importer Pte Ltd", product_of: "Product of Indonesia" } }} mode="proof" />);
    expect(screen.queryByText(/BPOM RI MD/)).not.toBeInTheDocument();
    expect(screen.queryByText(/SNI/)).not.toBeInTheDocument();
    expect(slot(container, "wrap_front_bpom_md")).toBeNull();
    expect(slot(container, "wrap_bpom_qr")).toBeNull();
    expect(await bars("ean13-svg")).toBeInTheDocument();
    expect(screen.queryByTestId("qr-svg")).not.toBeInTheDocument();
  });
});
