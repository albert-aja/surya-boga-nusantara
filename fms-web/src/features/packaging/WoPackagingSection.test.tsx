import { useState } from "react";
import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ workOrder: vi.fn(), profiles: vi.fn() }));
vi.mock("./api", () => ({ packagingApi: { workOrders: { get: api.workOrder }, profiles: { list: api.profiles } } }));
vi.mock("./SpecProofPanel", () => ({
  default: (p: { specId: string; versionNo: number; factoryId?: string }) => <div>proof {p.specId} v{p.versionNo} at {p.factoryId}</div>,
}));
vi.mock("../org/api", () => ({ orgApi: { factories: vi.fn().mockResolvedValue([{ id: "fa", name: "Tangerang" }, { id: "fb", name: "Ngawi" }]) } }));
vi.mock("../wo/api", () => ({
  woApi: { movements: vi.fn().mockResolvedValue([{ id: "m1", kind: "SCRAP", itemCode: "FILM-RAW", qty: 2, uom: "KG" }]) },
}));

import { renderWithProviders } from "../../test/renderWithProviders";
import { useAuthStore } from "../../store/authStore";
import WoPackagingSection from "./WoPackagingSection";
import type { ReleaseChoice } from "../wo/types";

const wo = (status: string) => ({ id: "w1", factoryId: "fa", status, plannedQty: 10, plannedBaseQty: 100, completedBaseQty: 40, uom: "ROLL" });
const pin = (over: object = {}) => ({
  specId: "s1", versionNo: 1, market: "DOMESTIC_ID", plantFactoryId: "fb", plantCode: "NGW", versionStatus: "ACTIVE", sample: false, ...over,
});
const view = (over: object = {}) => ({ kind: "CONVERSION", markets: ["DOMESTIC_ID"], pin: null, problem: null, ...over });

function Host({ status }: { status: string }) {
  const [choice, setChoice] = useState<ReleaseChoice>({});
  return (
    <>
      <WoPackagingSection workOrder={wo(status) as never} choice={choice} onChange={setChoice} />
      <output>{JSON.stringify(choice)}</output>
    </>
  );
}
const show = (status = "DRAFT") => renderWithProviders(<Host status={status} />);

describe("WoPackagingSection", () => {
  beforeEach(() => {
    useAuthStore.setState({ profile: { id: "u", fullName: "U", permissions: ["PACKAGING_VIEW"], orgWidePermissions: [], grants: [] }, loaded: true });
    api.workOrder.mockReset().mockResolvedValue(view());
    api.profiles.mockReset().mockResolvedValue([
      { id: "p1", factoryId: "fa", plantCode: "TNG", status: "ACTIVE" }, { id: "p2", factoryId: "fb", plantCode: "NGW", status: "ACTIVE" },
    ]);
  });

  it("hides itself for an item with no spec", async () => {
    api.workOrder.mockResolvedValue(view({ kind: null, markets: [] }));
    show();
    await vi.waitFor(() => expect(api.workOrder).toHaveBeenCalled());
    expect(screen.queryByText("Packaging")).not.toBeInTheDocument();
  });

  it("asks for the market when two are approved", async () => {
    api.workOrder.mockResolvedValue(view({ markets: ["DOMESTIC_ID", "EXPORT_SG"] }));
    show();
    await userEvent.click(await screen.findByRole("combobox", { name: "Market" }));
    await userEvent.click(await screen.findByRole("option", { name: "Export SG" }));
    expect(screen.getByRole("status")).toHaveTextContent('"market":"EXPORT_SG"');
  });

  it("offers another plant only for a conversion run", async () => {
    show();
    await userEvent.click(await screen.findByRole("combobox", { name: "Print for plant" }));
    await userEvent.click(await screen.findByRole("option", { name: /NGW/ }));
    expect(screen.getByRole("status")).toHaveTextContent('"printedForFactoryId":"fb"');
  });

  it("offers no plant choice for a packing run", async () => {
    api.workOrder.mockResolvedValue(view({ kind: "PACKING" }));
    show();
    expect(await screen.findByText("Packaging")).toBeInTheDocument();
    expect(screen.queryByRole("combobox", { name: "Print for plant" })).not.toBeInTheDocument();
  });

  it("shows the pin, the press proof for that plant, and the run quantities after release", async () => {
    api.workOrder.mockResolvedValue(view({ pin: pin() }));
    show("IN_PROGRESS");
    expect(await screen.findByText("Pinned: Domestic ID v1, plant NGW")).toBeInTheDocument();
    expect(screen.getByText("proof s1 v1 at fb")).toBeInTheDocument();
    expect(await screen.findByText("Scrapped: 2 KG FILM-RAW")).toBeInTheDocument();
    expect(screen.queryByText(/no longer the approved one/)).not.toBeInTheDocument();
  });

  it("warns when the spec has no approved version", async () => {
    api.workOrder.mockResolvedValue(view({ markets: [], problem: "PACKAGING_SPEC_NOT_ACTIVE" }));
    show();
    expect(await screen.findByText(/no approved version/)).toBeInTheDocument();
  });

  it("warns when the pinned version is no longer the approved one", async () => {
    api.workOrder.mockResolvedValue(view({ pin: pin({ versionStatus: "SUPERSEDED" }) }));
    show("IN_PROGRESS");
    expect(await screen.findByText(/no longer the approved one/)).toBeInTheDocument();
  });

  it("compares planned and completed in the same unit", async () => {
    api.workOrder.mockResolvedValue(view({ pin: pin() }));
    show("IN_PROGRESS");
    expect(await screen.findByText("Planned 100, completed 40 (base unit)")).toBeInTheDocument();
  });
});
