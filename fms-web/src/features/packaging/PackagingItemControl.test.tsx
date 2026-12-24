import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ setPackagingItem: vi.fn() }));
vi.mock("./api", () => ({ packagingApi: { specs: api } }));
vi.mock("../items/api", () => ({ itemsApi: { list: vi.fn().mockResolvedValue([{ id: "pk1", code: "PKG-1", name: "Pouch" }]) } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import { useAuthStore } from "../../store/authStore";
import PackagingItemControl from "./PackagingItemControl";

const as = (orgWide: string[]) =>
  useAuthStore.setState({ profile: { id: "u", fullName: "U", permissions: ["PACKAGING_VIEW", ...orgWide], orgWidePermissions: orgWide, grants: [] }, loaded: true });
const choose = async (option: RegExp | string) => {
  await userEvent.click(await screen.findByRole("button", { name: "Change" }));
  await userEvent.click(screen.getByRole("combobox", { name: "Printed packaging item" }));
  await userEvent.click(await screen.findByRole("option", { name: option }));
};

describe("PackagingItemControl", () => {
  beforeEach(() => {
    as(["PACKAGING_MANAGE"]);
    api.setPackagingItem.mockReset().mockResolvedValue({});
  });

  it("sets the printed packaging item", async () => {
    renderWithProviders(<PackagingItemControl specId="s1" itemId={null} />);
    expect(screen.getByText("Printed packaging: none")).toBeInTheDocument();
    await choose(/PKG-1/);
    await waitFor(() => expect(api.setPackagingItem).toHaveBeenCalledWith("s1", "pk1"));
  });

  it("clears it", async () => {
    renderWithProviders(<PackagingItemControl specId="s1" itemId="pk1" />);
    await choose("None");
    await waitFor(() => expect(api.setPackagingItem).toHaveBeenCalledWith("s1", null));
  });

  it("shows the server's refusal", async () => {
    api.setPackagingItem.mockRejectedValue({ response: { data: { message: "This packaging item already carries the art of another product" } } });
    renderWithProviders(<PackagingItemControl specId="s1" itemId={null} />);
    await choose(/PKG-1/);
    expect(await screen.findByText("This packaging item already carries the art of another product")).toBeInTheDocument();
  });

  it("offers no change without organization-wide PACKAGING_MANAGE", async () => {
    as([]);
    renderWithProviders(<PackagingItemControl specId="s1" itemId="pk1" />);
    expect(await screen.findByText("Printed packaging: PKG-1 – Pouch")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Change" })).not.toBeInTheDocument();
  });
});
