import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const list = vi.fn();

vi.mock("./api", () => ({ lotsApi: { list: (p: unknown) => list(p) } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import LotListPage from "./LotListPage";

const rows = [
  { id: "l1", itemId: "i1", itemCode: "RM-FLOUR", lotNo: "LOT-B", manufacturedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-06-01T00:00:00Z", status: "AVAILABLE" },
  { id: "l2", itemId: "i1", itemCode: "RM-FLOUR", lotNo: "LOT-A", manufacturedAt: "2026-12-02T00:00:00Z", expiresAt: "2027-01-01T00:00:00Z", status: "QUARANTINE" },
  { id: "l3", itemId: "i2", itemCode: "RM-SALT", lotNo: "LOT-C", manufacturedAt: null, expiresAt: null, status: "AVAILABLE" },
];

describe("LotListPage", () => {
  beforeEach(() => {
    list.mockReset().mockResolvedValue(rows);
  });

  it("lists lots sorted by expiry, soonest first, with no-expiry lots last", async () => {
    renderWithProviders(<LotListPage />, { path: "/lots", url: "/lots" });
    await screen.findByText("LOT-A");
    const lotNos = screen.getAllByRole("link").map((a) => a.textContent);
    expect(lotNos).toEqual(["LOT-A", "LOT-B", "LOT-C"]);
  });

  it("filters by status on the loaded page", async () => {
    renderWithProviders(<LotListPage />, { path: "/lots", url: "/lots" });
    await screen.findByText("LOT-A");
    await userEvent.click(screen.getByRole("combobox", { name: "Status" }));
    await userEvent.click(screen.getByRole("option", { name: "Quarantine" }));
    expect(screen.getByText("LOT-A")).toBeInTheDocument();
    expect(screen.queryByText("LOT-B")).not.toBeInTheDocument();
  });

  it("links each lot to its page", async () => {
    renderWithProviders(<LotListPage />, { path: "/lots", url: "/lots" });
    const link = await screen.findByRole("link", { name: "LOT-A" });
    expect(link).toHaveAttribute("href", "/lots/l2");
  });

  it("says when there are no lots", async () => {
    list.mockResolvedValue([]);
    renderWithProviders(<LotListPage />, { path: "/lots", url: "/lots" });
    expect(await screen.findByText("No lots")).toBeInTheDocument();
  });
});
