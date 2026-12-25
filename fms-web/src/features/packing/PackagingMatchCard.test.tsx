import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ get: vi.fn(), check: vi.fn() }));
vi.mock("./api", () => ({ packingApi: { match: api } }));
vi.mock("../packaging/SpecProofPanel", () => ({ default: (p: { specId: string; versionNo: number }) => <div>proof {p.specId} v{p.versionNo}</div> }));

import { useAuthStore } from "../../store/authStore";
import { renderWithProviders } from "../../test/renderWithProviders";
import PackagingMatchCard from "./PackagingMatchCard";

const as = (permissions: string[]) =>
  useAuthStore.setState({ profile: { id: "u", fullName: "U", permissions, orgWidePermissions: [], grants: [] }, loaded: true });
const art = { specId: "s1", specVersionId: "v1", versionNo: 1, brand: "LOKA", flavorCode: "CHOC", itemId: "i", itemCode: "LOKA-40", market: "DOMESTIC_ID", plantCode: "TNG", sample: false };
const roll = { lotId: "r1", lotNo: "FILM-1", art, issued: true };
const view = (over: object = {}) => api.get.mockResolvedValue({ required: true, expected: [art], issued: [roll], last: null, ...over });
const last = (over: object) => ({ id: "c1", createdAt: "2026-12-24T01:00:00Z", flagCodes: "PACKAGING_MATCH_VERIFIED", blocking: false, stale: false, loaded: [roll], ...over });
const show = () => renderWithProviders(<PackagingMatchCard lotId="l1" factoryId="fa" open />);

describe("PackagingMatchCard", () => {
  beforeEach(() => {
    as(["PACK_CHECK", "PACKAGING_VIEW"]);
    api.get.mockReset();
    api.check.mockReset().mockResolvedValue({ id: "c1", flagCodes: "PACKAGING_MATCH_VERIFIED", blocking: false, metrics: {} });
  });

  it("is hidden for a lot without a spec", async () => {
    view({ required: false, expected: [], issued: [] });
    show();
    await waitFor(() => expect(api.get).toHaveBeenCalledWith("l1", "fa"));
    expect(screen.queryByText("Packaging match")).not.toBeInTheDocument();
  });

  it("shows what is expected, the issued rolls and the press proof", async () => {
    view();
    show();
    expect(await screen.findByText("Packaging match")).toBeInTheDocument();
    expect(screen.getByText(/FILM-1/)).toBeInTheDocument();
    expect(screen.getByText("proof s1 v1")).toBeInTheDocument();
  });

  it("checks the scanned numbers, each once", async () => {
    view();
    show();
    const scan = await screen.findByLabelText("Scan a roll");
    await userEvent.type(scan, "FILM-2{Enter} FILM-2 {Enter}FILM-3{Enter}");
    await userEvent.click(screen.getByRole("button", { name: "Check match" }));
    await waitFor(() => expect(api.check).toHaveBeenCalled());
    expect(api.check.mock.calls[0][1]).toEqual({ factoryId: "fa", packagingLotIds: [], packagingLotNos: ["FILM-2", "FILM-3"], deviceTime: expect.any(String) });
  });

  it("will not check until something is scanned", async () => {
    view();
    show();
    expect(await screen.findByRole("button", { name: "Check match" })).toBeDisabled();
  });

  it("marks the differing plant", async () => {
    view({ last: last({ flagCodes: "PACKAGING_MISMATCH_BLOCK,PLANT_MISMATCH", blocking: true, loaded: [{ lotNo: "FILM-X", art: { ...art, plantCode: "NGW" }, issued: true }] }) });
    show();
    const wrong = await screen.findByText("Plant: NGW, expected TNG");
    expect(wrong).toBeInTheDocument();
    expect(screen.queryByText(/Flavor: /)).not.toBeInTheDocument();
  });

  it("says a pass is out of date", async () => {
    view({ last: last({ stale: true }) });
    show();
    expect(await screen.findByText(/out of date/i)).toBeInTheDocument();
  });

  it("keeps the proof and the scan field from people who may not use them", async () => {
    as(["QC_VIEW"]);
    view();
    show();
    expect(await screen.findByText("Packaging match")).toBeInTheDocument();
    expect(screen.queryByText("proof s1 v1")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Scan a roll")).not.toBeInTheDocument();
  });
});
