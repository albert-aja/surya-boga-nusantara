import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const list = vi.hoisted(() => vi.fn());
vi.mock("./api", () => ({ packagingApi: { specs: { list, create: vi.fn() } } }));
vi.mock("../items/api", () => ({ itemsApi: { list: vi.fn().mockResolvedValue([]) } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import { useAuthStore } from "../../store/authStore";
import SpecListPage from "./SpecListPage";

function as(permissions: string[], orgWide: string[]) {
  useAuthStore.setState({ profile: { id: "u", fullName: "U", permissions, orgWidePermissions: orgWide, grants: [] }, loaded: true });
}

const spec = (over: object) => ({
  id: "s1", itemId: "i1", itemCode: "LOKA-ORIGINAL-30G", itemName: "Loka Original 30 g", market: "DOMESTIC_ID", brand: "LOKA", flavorCode: "ORIGINAL",
  sizeCode: "30g", packagingItemId: null, currentVersionNo: 1, currentStatus: "ACTIVE", latestVersionNo: 2, latestStatus: "IN_REVIEW", sample: true, currentSample: true, ...over,
});

describe("SpecListPage", () => {
  beforeEach(() => {
    as(["PACKAGING_VIEW"], []);
    list.mockReset().mockResolvedValue([
      spec({}),
      spec({ id: "s2", itemCode: "TEYA-LYCHEE-450ML", itemName: "Teya Lychee 450 mL", market: "EXPORT_SG", brand: "TEYA", flavorCode: "LYCHEE", sizeCode: "450mL",
        currentVersionNo: null, currentStatus: null, latestVersionNo: 1, latestStatus: "DRAFT", sample: false, currentSample: false }),
    ]);
  });

  it("lists specs with market, brand, status and sample, linking to the detail page", async () => {
    renderWithProviders(<SpecListPage />);
    const row = (await screen.findByText("LOKA-ORIGINAL-30G")).closest("tr") as HTMLElement;
    expect(row).toHaveTextContent("Domestic ID");
    expect(row).toHaveTextContent("LOKA");
    expect(row).toHaveTextContent("30g");
    expect(row).toHaveTextContent("v1 Active");
    expect(row).toHaveTextContent("v2 In review");
    expect(row).toHaveTextContent("Sample");
    expect(screen.getByRole("link", { name: "LOKA-ORIGINAL-30G" })).toHaveAttribute("href", "/packaging/specs/s1");
    const other = screen.getByText("TEYA-LYCHEE-450ML").closest("tr") as HTMLElement;
    expect(other).toHaveTextContent("v1 Draft");
    expect(other).not.toHaveTextContent("Sample");
  });

  it("filters by brand and market on the server and by text in the browser", async () => {
    renderWithProviders(<SpecListPage />);
    await screen.findByText("LOKA-ORIGINAL-30G");
    await userEvent.type(screen.getByLabelText("Search"), "lychee");
    expect(screen.queryByText("LOKA-ORIGINAL-30G")).not.toBeInTheDocument();
    expect(screen.getByText("TEYA-LYCHEE-450ML")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("combobox", { name: "Brand" }));
    await userEvent.click(await screen.findByRole("option", { name: "TEYA" }));
    await userEvent.click(screen.getByRole("combobox", { name: "Market" }));
    await userEvent.click(await screen.findByRole("option", { name: "Export SG" }));
    await waitFor(() => expect(list).toHaveBeenCalledWith({ brand: "TEYA", market: "EXPORT_SG" }));
  });

  it("shows New spec only with organization-wide PACKAGING_MANAGE", async () => {
    as(["PACKAGING_VIEW", "PACKAGING_MANAGE"], []);
    const first = renderWithProviders(<SpecListPage />);
    await screen.findByText("LOKA-ORIGINAL-30G");
    expect(screen.queryByRole("button", { name: /new spec/i })).not.toBeInTheDocument();
    first.unmount();
    as(["PACKAGING_VIEW", "PACKAGING_MANAGE"], ["PACKAGING_MANAGE"]);
    renderWithProviders(<SpecListPage />);
    expect(await screen.findByRole("button", { name: /new spec/i })).toBeInTheDocument();
  });

  it("marks Sample by the version in force, not by a newer draft", async () => {
    list.mockResolvedValue([spec({ sample: true, currentSample: false })]);
    renderWithProviders(<SpecListPage />);
    const row = (await screen.findByText("LOKA-ORIGINAL-30G")).closest("tr") as HTMLElement;
    expect(row).not.toHaveTextContent("Sample");
  });
});
