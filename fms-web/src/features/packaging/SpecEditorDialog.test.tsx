import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ create: vi.fn(), update: vi.fn(), newVersion: vi.fn() }));
vi.mock("./api", () => ({ packagingApi: { specs: api } }));
vi.mock("../items/api", () => ({
  itemsApi: {
    list: vi.fn(({ kind }: { kind: string }) => Promise.resolve(kind === "PACKAGING"
      ? [{ id: "pk1", code: "PKG-LOKA-30G", name: "Loka pouch 30 g" }]
      : [{ id: "i1", code: "LOKA-ORIGINAL-30G", name: "Loka Original 30 g" }])),
  },
}));

import { renderWithProviders } from "../../test/renderWithProviders";
import SpecEditorDialog from "./SpecEditorDialog";
import type { SpecContent, SpecVersion } from "./types";

const content = (over: Partial<SpecContent["4_market_region"]> = {}): SpecContent => ({
  brand: "LOKA", layout_family: "BATIK_WHITE_GROUND_V1", flavor_code: "RENDANG",
  "2_flavor_recipe": {
    flavor_name: { id: "Rendang", en: "Rendang" }, ingredients_text: { en: "Cassava" }, allergens_bold: { id: [], en: [] },
    nutrition: { serving_size: "30 g", rows: [{ label: { en: "Total energy" }, per_serving: "150 kkal" }] },
  },
  "3_pack_size": { size_code: "30g", net_weight_display: "30 g", servings_per_pack: 1 },
  "4_market_region": { languages: ["en"], handling_icons: ["RESEAL"], consumer_care: {}, ...over },
});

const version = (c: SpecContent): SpecVersion => ({
  id: "v2", specId: "s1", versionNo: 2, status: "DRAFT", sample: true, effectiveFrom: "2026-12-01", createdBy: "u", submittedBy: null,
  approvedBy: null, decidedAt: null, decisionNote: null, content: c,
});

const type = async (label: string, value: string) => userEvent.type(screen.getByLabelText(label), value);
const pick = async (label: string, option: string | RegExp) => {
  await userEvent.click(screen.getByRole("combobox", { name: label }));
  await userEvent.click(await screen.findByRole("option", { name: option }));
};

describe("SpecEditorDialog", () => {
  beforeEach(() => {
    api.create.mockReset().mockResolvedValue({ summary: { id: "new1" }, versions: [] });
    api.update.mockReset().mockResolvedValue({});
    api.newVersion.mockReset().mockResolvedValue({});
  });

  it("shows the Domestic fields for Domestic and the Export fields for Export", () => {
    const first = renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="create" market="DOMESTIC_ID" />);
    expect(screen.getByLabelText("SNI")).toBeInTheDocument();
    expect(screen.getByLabelText("BPOM QR content")).toBeInTheDocument();
    expect(screen.queryByLabelText("Importer")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Product of")).not.toBeInTheDocument();
    first.unmount();
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="create" market="EXPORT_SG" />);
    expect(screen.getByLabelText("Importer")).toBeInTheDocument();
    expect(screen.getByLabelText("Product of")).toBeInTheDocument();
    expect(screen.queryByLabelText("SNI")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("BPOM QR content")).not.toBeInTheDocument();
  });

  it("swaps the weight for a volume and picks a Teya flavor when the brand changes", async () => {
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="create" market="DOMESTIC_ID" />);
    expect(screen.getByLabelText("Net weight")).toBeInTheDocument();
    await pick("Brand", "TEYA");
    expect(screen.getByLabelText("Net volume")).toBeInTheDocument();
    expect(screen.queryByLabelText("Net weight")).not.toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Flavor" })).toHaveTextContent("APPLE_TEA");
  });

  it("saves a mostly blank draft in a shape the server accepts", async () => {
    const created = vi.fn();
    const close = vi.fn();
    renderWithProviders(<SpecEditorDialog open onClose={close} mode="create" market="DOMESTIC_ID" onCreated={created} />);
    const save = screen.getByRole("button", { name: "Save draft" });
    expect(save).toBeDisabled();
    await pick("Product", /Loka Original 30 g/);
    await type("Size code", "30g");
    await type("Net weight", "30 g");
    await userEvent.click(save);
    await waitFor(() => expect(api.create).toHaveBeenCalledTimes(1));
    const input = api.create.mock.calls[0][0];
    expect(input).toMatchObject({ itemId: "i1", market: "DOMESTIC_ID", sample: false });
    expect(input.content["3_pack_size"]).toEqual({ size_code: "30g", net_weight_display: "30 g", servings_per_pack: 1 });
    expect(input.content["4_market_region"].languages).toEqual(["id"]);
    await waitFor(() => expect(created).toHaveBeenCalledWith("new1"));
    expect(close).toHaveBeenCalled();
  });

  it("does not save with less than one serving", async () => {
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="edit" specId="s1" market="DOMESTIC_ID" version={version(content())} />);
    const servings = screen.getByLabelText("Servings per pack");
    await userEvent.clear(servings);
    await userEvent.type(servings, "0");
    expect(screen.getByRole("button", { name: "Save draft" })).toBeDisabled();
  });

  it("limits short fields to the server's length", () => {
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="create" market="DOMESTIC_ID" />);
    expect(screen.getByLabelText("Size code")).toHaveAttribute("maxlength", "20");
    expect(screen.getByLabelText("Net weight")).toHaveAttribute("maxlength", "20");
    expect(screen.getByLabelText("Flavor name (Indonesian)")).toHaveAttribute("maxlength", "100");
  });

  it("never echoes Domestic marks back for an Export draft, and keeps the stored sample flag", async () => {
    const stale = content({ regulatory: { sni_standard_back: "SNI 1", bpom_qr_payload: "x" }, importer: "Imp", product_of: "Indonesia" });
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="edit" specId="s1" market="EXPORT_SG" version={version(stale)} />);
    await userEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(api.update).toHaveBeenCalledTimes(1));
    const [id, no, input] = api.update.mock.calls[0];
    expect([id, no]).toEqual(["s1", 2]);
    expect(input).toMatchObject({ effectiveFrom: "2026-12-01", sample: true });
    expect(input.content["4_market_region"].regulatory).toEqual({ sni_standard_back: null, bpom_qr_payload: null });
  });

  it("starts a new version prefilled from the old one", async () => {
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="newVersion" specId="s1" market="EXPORT_SG" from={version(content())} />);
    expect(screen.getByLabelText("Flavor name (English)")).toHaveValue("Rendang");
    expect(screen.getByLabelText("Nutrient 1 (English)")).toHaveValue("Total energy");
    await userEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(api.newVersion).toHaveBeenCalledTimes(1));
    expect(api.newVersion.mock.calls[0][0]).toBe("s1");
  });

  it("adds and removes nutrition rows", async () => {
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="create" market="DOMESTIC_ID" />);
    await userEvent.click(screen.getByRole("button", { name: "Add nutrient" }));
    expect(screen.getByLabelText("Nutrient 2 (Indonesian)")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Remove nutrient 2" }));
    expect(screen.queryByLabelText("Nutrient 2 (Indonesian)")).not.toBeInTheDocument();
  });

  it("keeps the dialog open and shows the server's message on an error", async () => {
    api.update.mockRejectedValue({ response: { data: { message: "brand must be LOKA" } } });
    const close = vi.fn();
    renderWithProviders(<SpecEditorDialog open onClose={close} mode="edit" specId="s1" market="DOMESTIC_ID" version={version(content())} />);
    await userEvent.click(screen.getByRole("button", { name: "Save draft" }));
    expect(await within(screen.getByRole("dialog")).findByText("brand must be LOKA")).toBeInTheDocument();
    expect(close).not.toHaveBeenCalled();
  });

  it("sends the chosen printed packaging item with a new spec", async () => {
    renderWithProviders(<SpecEditorDialog open onClose={vi.fn()} mode="create" market="DOMESTIC_ID" itemId="i1" />);
    await pick("Printed packaging item (optional)", /PKG-LOKA-30G/);
    await type("Size code", "30g");
    await type("Net weight", "30 g");
    await userEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(api.create).toHaveBeenCalledWith(expect.objectContaining({ packagingItemId: "pk1" })));
  });
});
