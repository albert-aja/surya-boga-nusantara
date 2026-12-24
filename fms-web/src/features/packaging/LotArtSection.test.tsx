import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ get: vi.fn(), record: vi.fn(), profiles: vi.fn() }));
vi.mock("./api", () => ({ packagingApi: { lotArt: api, profiles: { list: api.profiles } } }));
vi.mock("../org/api", () => ({ orgApi: { factories: vi.fn().mockResolvedValue([{ id: "fa", name: "Tangerang" }]) } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import { useAuthStore } from "../../store/authStore";
import LotArtSection from "./LotArtSection";

const as = (permissions: string[]) =>
  useAuthStore.setState({ profile: { id: "u", fullName: "U", permissions, orgWidePermissions: [], grants: [] }, loaded: true });
const art = (source: string) => ({
  specId: "s1", versionNo: 2, market: "DOMESTIC_ID", plantCode: "TNG", source, woId: source === "CONVERSION" ? "w1" : null, recordedAt: "2026-12-24T00:00:00Z", sample: false,
});
const choices = [{ specVersionId: "v2", specId: "s1", market: "DOMESTIC_ID", versionNo: 2, status: "ACTIVE" }];
const given = (over: object) => api.get.mockResolvedValue({ applicable: true, art: null, choices, ...over });
const show = () => renderWithProviders(<LotArtSection lotId="l1" />);

describe("LotArtSection", () => {
  beforeEach(() => {
    as(["PACKAGING_VIEW", "QA_RELEASE"]);
    api.get.mockReset();
    api.record.mockReset().mockResolvedValue({});
    api.profiles.mockReset().mockResolvedValue([{ id: "p1", factoryId: "fa", plantCode: "TNG", status: "ACTIVE" }]);
  });

  it("is hidden for a lot that is not printed packaging", async () => {
    given({ applicable: false });
    show();
    await waitFor(() => expect(api.get).toHaveBeenCalled());
    expect(screen.queryByText("Printed art")).not.toBeInTheDocument();
  });

  it("shows the recorded art and links the print run", async () => {
    given({ art: art("CONVERSION") });
    show();
    expect(await screen.findByText("Domestic ID v2, printed for TNG (printed in-house)")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Print run" })).toHaveAttribute("href", "/work-orders/w1");
    expect(screen.queryByRole("button", { name: /art/i })).not.toBeInTheDocument();
  });

  it("says when no art is recorded and lets QA record supplier art", async () => {
    given({});
    show();
    expect(await screen.findByText("No art recorded for this lot.")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Record art" }));
    await userEvent.click(screen.getByRole("combobox", { name: "Art version" }));
    await userEvent.click(await screen.findByRole("option", { name: "Domestic ID v2 (Active)" }));
    await userEvent.click(screen.getByRole("combobox", { name: "Printed for plant" }));
    await userEvent.click(await screen.findByRole("option", { name: /TNG/ }));
    await userEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(api.record).toHaveBeenCalledWith("l1", { specVersionId: "v2", printedForFactoryId: "fa" }));
  });

  it("offers to correct a supplier record", async () => {
    given({ art: art("SUPPLIER") });
    show();
    expect(await screen.findByRole("button", { name: "Correct art" })).toBeInTheDocument();
  });

  it("offers nothing without QA_RELEASE", async () => {
    as(["PACKAGING_VIEW"]);
    given({});
    show();
    expect(await screen.findByText("No art recorded for this lot.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Record art" })).not.toBeInTheDocument();
  });

  it("says so when the art cannot be loaded", async () => {
    api.get.mockRejectedValue({ response: { status: 422, data: { message: "The plant of this lot is not clear" } } });
    show();
    expect(await screen.findByText("The plant of this lot is not clear")).toBeInTheDocument();
  });

  it("says another plant keeps the art when this user may not see it", async () => {
    api.get.mockRejectedValue({ response: { status: 404, data: { message: "Lot not found" } } });
    show();
    expect(await screen.findByText("The art of this lot is kept by another plant.")).toBeInTheDocument();
    expect(screen.queryByText("Lot not found")).not.toBeInTheDocument();
  });
});
