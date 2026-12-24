import { screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ list: vi.fn() }));
vi.mock("./api", () => ({ packagingApi: { specs: api } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import ItemPackagingSection from "./ItemPackagingSection";

const spec = (over: object) => ({
  id: "s1", itemId: "i1", itemCode: "X", itemName: "X", market: "DOMESTIC_ID", brand: "LOKA", flavorCode: "ORIGINAL", sizeCode: "30g",
  packagingItemId: null, currentVersionNo: 1, currentStatus: "ACTIVE", latestVersionNo: 2, latestStatus: "DRAFT", sample: false, currentSample: false, ...over,
});

describe("ItemPackagingSection", () => {
  it("labels the version in force as sample even when the newer draft is not", async () => {
    api.list.mockResolvedValue([spec({ currentSample: true })]);
    renderWithProviders(<ItemPackagingSection itemId="i1" />);
    expect(await screen.findByText("v1 Active")).toBeInTheDocument();
    expect(screen.getByText("Sample")).toBeInTheDocument();
  });

  it("does not call a real active version sample because of a sample draft", async () => {
    api.list.mockResolvedValue([spec({ sample: true })]);
    renderWithProviders(<ItemPackagingSection itemId="i1" />);
    expect(await screen.findByText("v1 Active")).toBeInTheDocument();
    expect(screen.queryByText("Sample")).not.toBeInTheDocument();
  });
});
