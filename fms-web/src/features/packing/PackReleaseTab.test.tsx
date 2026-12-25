import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ netWeight: vi.fn(), map: vi.fn() }));
vi.mock("./api", () => ({ packingApi: api }));
vi.mock("./PackagingMatchCard", () => ({ default: () => null }));
vi.mock("./QaReleaseCard", () => ({ default: () => null }));
vi.mock("../org/api", () => ({
  orgApi: { factories: vi.fn().mockResolvedValue([{ id: "fa", code: "TNG", name: "Tangerang" }, { id: "fb", code: "NGW", name: "Ngawi" }]) },
}));

import { useAuthStore } from "../../store/authStore";
import { renderWithProviders } from "../../test/renderWithProviders";
import type { LotDetail } from "../lots/types";
import PackReleaseTab from "./PackReleaseTab";

const as = (permissions: string[]) =>
  useAuthStore.setState({ profile: { id: "u", fullName: "U", permissions, orgWidePermissions: [], grants: [] }, loaded: true });
const at = (...factories: string[]) =>
  ({ header: { id: "l1" }, producedBy: [], stock: factories.map((factoryId) => ({ factoryId, warehouseId: "w", binId: null, qty: 1 })) }) as unknown as LotDetail;
const show = (lot = at("fa")) => renderWithProviders(<PackReleaseTab lot={lot} />);
const result = { id: "c1", checkType: "NET_WEIGHT", flagCodes: "UNDERWEIGHT_LEGAL_STOP", blocking: true, metrics: { meanG: 480.5 } };

describe("PackReleaseTab", () => {
  beforeEach(() => {
    as(["PACK_CHECK"]);
    api.netWeight.mockReset().mockResolvedValue(result);
    api.map.mockReset().mockResolvedValue({ ...result, checkType: "MAP", flagCodes: "", blocking: false, metrics: { o2Pct: 0.5 } });
  });

  it("asks for a factory only when the lot is in two", async () => {
    show();
    expect(screen.queryByLabelText("Factory")).not.toBeInTheDocument();
  });

  it("sends the chosen factory when the lot is in two", async () => {
    show(at("fa", "fb"));
    await userEvent.click(screen.getByLabelText("Factory"));
    await userEvent.click(await screen.findByRole("option", { name: /Ngawi/ }));
    await userEvent.type(screen.getByLabelText("Sample weights (g)"), "500");
    await userEvent.click(screen.getByRole("button", { name: "Record net weight" }));
    await waitFor(() => expect(api.netWeight).toHaveBeenCalledWith("l1", expect.objectContaining({ factoryId: "fb" }), expect.any(String)));
  });

  it("records sample weights, reading a comma inside a number as a decimal", async () => {
    show();
    await userEvent.type(screen.getByLabelText("Sample weights (g)"), "500 501,5{Enter}499");
    await userEvent.type(screen.getByLabelText("Units in lot (optional)"), "1000");
    await userEvent.click(screen.getByRole("button", { name: "Record net weight" }));
    await waitFor(() => expect(api.netWeight).toHaveBeenCalled());
    expect(api.netWeight.mock.calls[0][1]).toEqual({ factoryId: "fa", sampleWeightsG: [500, 501.5, 499], unitsInLot: 1000, deviceTime: expect.any(String) });
  });

  it("does not send weights it cannot read", async () => {
    show();
    await userEvent.type(screen.getByLabelText("Sample weights (g)"), "500 abc");
    expect(screen.getByRole("button", { name: "Record net weight" })).toBeDisabled();
  });

  it("records MAP with the seal result", async () => {
    show();
    await userEvent.type(screen.getByLabelText("Oxygen O₂ (%)"), "0.5");
    await userEvent.click(screen.getByLabelText("Seal test"));
    await userEvent.click(await screen.findByRole("option", { name: "Failed" }));
    await userEvent.click(screen.getByRole("button", { name: "Record MAP" }));
    await waitFor(() => expect(api.map).toHaveBeenCalled());
    expect(api.map.mock.calls[0][1]).toEqual({ factoryId: "fa", o2Pct: 0.5, sealTestPassed: false, deviceTime: expect.any(String) });
  });

  it("shows the result flags and metrics", async () => {
    show();
    await userEvent.type(screen.getByLabelText("Sample weights (g)"), "480");
    await userEvent.click(screen.getByRole("button", { name: "Record net weight" }));
    expect(await screen.findByText("Underweight — legal stop")).toBeInTheDocument();
    expect(screen.getByText(/Mean weight \(g\): 480.5/)).toBeInTheDocument();
    expect(screen.getByText(/blocks release/i)).toBeInTheDocument();
  });

  it("shows the server refusal", async () => {
    api.netWeight.mockRejectedValue({ response: { data: { message: "No active NET_WEIGHT profile" } } });
    show();
    await userEvent.type(screen.getByLabelText("Sample weights (g)"), "480");
    await userEvent.click(screen.getByRole("button", { name: "Record net weight" }));
    expect(await screen.findByText("No active NET_WEIGHT profile")).toBeInTheDocument();
  });

  it("a retry reuses the idempotency key, and changed input does not", async () => {
    api.netWeight.mockRejectedValueOnce(new Error("offline")).mockRejectedValueOnce(new Error("offline"));
    show();
    const weights = screen.getByLabelText("Sample weights (g)");
    const send = screen.getByRole("button", { name: "Record net weight" });
    await userEvent.type(weights, "480");
    await userEvent.click(send);
    await waitFor(() => expect(send).toBeEnabled());
    await userEvent.click(send);
    await waitFor(() => expect(api.netWeight).toHaveBeenCalledTimes(2));
    expect(api.netWeight.mock.calls[1]).toEqual(api.netWeight.mock.calls[0]);
    await userEvent.type(weights, " 481");
    await userEvent.click(send);
    await waitFor(() => expect(api.netWeight).toHaveBeenCalledTimes(3));
    expect(api.netWeight.mock.calls[2][2]).not.toBe(api.netWeight.mock.calls[0][2]);
  });
});
