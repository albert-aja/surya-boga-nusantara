import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  get: vi.fn(), version: vi.fn(), list: vi.fn(), submit: vi.fn(), discard: vi.fn(), approve: vi.fn(), reject: vi.fn(), retire: vi.fn(), newVersion: vi.fn(), setPackagingItem: vi.fn(),
}));
vi.mock("./api", () => ({ packagingApi: { specs: api } }));
vi.mock("./SpecProofPanel", () => ({ default: ({ versionNo }: { versionNo: number }) => <div>proof of v{versionNo}</div> }));
vi.mock("../items/api", () => ({ itemsApi: { list: vi.fn().mockResolvedValue([{ id: "pk1", code: "PKG-LOKA-30G", name: "Loka pouch 30 g" }]) } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import { useAuthStore } from "../../store/authStore";
import SpecDetailPage from "./SpecDetailPage";

function as(id: string, orgWide: string[]) {
  useAuthStore.setState({ profile: { id, fullName: "U", permissions: ["PACKAGING_VIEW", ...orgWide], orgWidePermissions: orgWide, grants: [] }, loaded: true });
}
const author = () => as("author", ["PACKAGING_MANAGE"]);
const approver = (id = "approver") => as(id, ["PACKAGING_APPROVE"]);

const summary = {
  id: "s1", itemId: "i1", itemCode: "LOKA-ORIGINAL-30G", itemName: "Loka Original 30 g", market: "DOMESTIC_ID", brand: "LOKA", flavorCode: "ORIGINAL",
  sizeCode: "30g", packagingItemId: null, currentVersionNo: null, currentStatus: null, latestVersionNo: 1, latestStatus: "DRAFT", sample: false,
};
const version = (status: string, over: object = {}) => ({
  id: "v1", specId: "s1", versionNo: 1, status, sample: false, effectiveFrom: "2026-12-23", createdBy: "author", submittedBy: status === "DRAFT" ? null : "author",
  approvedBy: null, decidedAt: null, decisionNote: null,
  content: {
    brand: "LOKA", layout_family: "BATIK_WHITE_GROUND_V1", flavor_code: "ORIGINAL", "2_flavor_recipe": { flavor_name: { id: "Original" } },
    "3_pack_size": { size_code: "30g", net_weight_display: "30 g", servings_per_pack: 1 }, "4_market_region": { languages: ["id"] },
  },
  ...over,
});
function given(status: string, over: object = {}) {
  const v = version(status, over);
  api.get.mockResolvedValue({ summary: { ...summary, latestStatus: status }, versions: [v] });
  api.version.mockResolvedValue(v);
}
const show = () => renderWithProviders(<SpecDetailPage />, { path: "/packaging/specs/:id", url: "/packaging/specs/s1" });
const button = (name: string) => screen.queryByRole("button", { name });
const ready = () => screen.findByText("proof of v1");

describe("SpecDetailPage", () => {
  beforeEach(() => {
    for (const f of Object.values(api)) f.mockReset().mockResolvedValue({});
    api.list.mockResolvedValue([]);
    author();
    given("DRAFT");
  });

  it("lets the author submit, edit or discard a draft", async () => {
    show();
    await ready();
    await userEvent.click(screen.getByRole("button", { name: "Submit for review" }));
    await waitFor(() => expect(api.submit).toHaveBeenCalledWith("s1", 1));
    expect(button("Edit draft")).toBeInTheDocument();
    expect(button("Discard draft")).toBeInTheDocument();
    expect(button("Approve")).not.toBeInTheDocument();
  });

  it("offers no draft actions to a viewer", async () => {
    as("author", []);
    show();
    await ready();
    for (const name of ["Submit for review", "Edit draft", "Discard draft", "New version"]) expect(button(name)).not.toBeInTheDocument();
  });

  it("lets another approver decide and needs a note to reject", async () => {
    given("IN_REVIEW");
    approver();
    show();
    await ready();
    expect(button("Approve")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Reject" }));
    const dialog = screen.getByRole("dialog");
    await userEvent.click(within(dialog).getByRole("button", { name: "Confirm reject" }));
    expect(within(dialog).getByText("A note is required")).toBeInTheDocument();
    expect(api.reject).not.toHaveBeenCalled();
    await userEvent.type(within(dialog).getByRole("textbox"), "wrong art");
    await userEvent.click(within(dialog).getByRole("button", { name: "Confirm reject" }));
    await waitFor(() => expect(api.reject).toHaveBeenCalledWith("s1", 1, "wrong art"));
  });

  it("does not let the submitter decide", async () => {
    given("IN_REVIEW");
    approver("author");
    show();
    await ready();
    expect(button("Approve")).not.toBeInTheDocument();
    expect(button("Reject")).not.toBeInTheDocument();
  });

  it("offers Retire only on an active version", async () => {
    approver();
    given("ACTIVE");
    const first = show();
    await ready();
    expect(button("Retire")).toBeInTheDocument();
    first.unmount();
    given("SUPERSEDED");
    show();
    await ready();
    expect(button("Retire")).not.toBeInTheDocument();
  });

  it("opens a prefilled new version when nothing is open", async () => {
    given("ACTIVE");
    show();
    await ready();
    await userEvent.click(screen.getByRole("button", { name: "New version" }));
    expect(screen.getByLabelText("Flavor name (Indonesian)")).toHaveValue("Original");
  });

  it("shows the server's list of missing fields when a submit is refused", async () => {
    api.submit.mockRejectedValue({ response: { data: { message: "Spec is incomplete: handling_icons, sni_standard_back" } } });
    show();
    await ready();
    await userEvent.click(screen.getByRole("button", { name: "Submit for review" }));
    expect(await screen.findByText("Spec is incomplete: handling_icons, sni_standard_back")).toBeInTheDocument();
  });

  it("says approved only for a version that was approved", async () => {
    // The server keeps the rejecter in approvedBy.
    given("DRAFT", { approvedBy: "someone", decidedAt: "2026-12-20T10:00:00Z", decisionNote: "redo" });
    const first = show();
    await ready();
    expect(screen.queryByText(/approved on/i)).not.toBeInTheDocument();
    expect(screen.getByText("Decision note: redo")).toBeInTheDocument();
    first.unmount();
    given("ACTIVE", { approvedBy: "someone", decidedAt: "2026-12-20T10:00:00Z" });
    show();
    await ready();
    expect(screen.getByText(/approved on/i)).toBeInTheDocument();
  });

  it("links to the other market and the other sizes", async () => {
    api.list.mockImplementation((p: { itemId?: string }) => Promise.resolve(p.itemId
      ? [summary, { ...summary, id: "s2", market: "EXPORT_SG" }]
      : [summary, { ...summary, id: "s3", itemId: "i3", sizeCode: "60g" }]));
    show();
    await ready();
    expect(await screen.findByRole("link", { name: "Export SG" })).toHaveAttribute("href", "/packaging/specs/s2");
    expect(await screen.findByRole("link", { name: "60g" })).toHaveAttribute("href", "/packaging/specs/s3");
    expect(api.list).toHaveBeenCalledWith({ brand: "LOKA", flavorCode: "ORIGINAL", market: "DOMESTIC_ID" });
  });

  it("shows the new draft after New version is saved", async () => {
    const v1 = version("ACTIVE");
    const v2 = { ...version("DRAFT"), id: "v2", versionNo: 2 };
    api.get
      .mockResolvedValueOnce({ summary: { ...summary, currentVersionNo: 1, currentStatus: "ACTIVE" }, versions: [v1] })
      .mockResolvedValue({ summary: { ...summary, currentVersionNo: 1, currentStatus: "ACTIVE", latestVersionNo: 2 }, versions: [v1, v2] });
    api.version.mockImplementation((_id: string, no: number) => Promise.resolve(no === 2 ? v2 : v1));
    api.newVersion.mockResolvedValue(v2);
    show();
    await ready();
    await userEvent.click(screen.getByRole("button", { name: "New version" }));
    await userEvent.click(screen.getByRole("button", { name: "Save draft" }));
    expect(await screen.findByText("proof of v2")).toBeInTheDocument();
  });

  it("says so and offers a retry when the version cannot be loaded", async () => {
    api.version.mockRejectedValueOnce(new Error("down"));
    show();
    expect(await screen.findByText("Could not load this version.")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Retry" }));
    await ready();
  });

  it("names the printed packaging item of the spec", async () => {
    api.get.mockResolvedValue({ summary: { ...summary, packagingItemId: "pk1" }, versions: [version("DRAFT")] });
    show();
    expect(await screen.findByText("Printed packaging: PKG-LOKA-30G – Loka pouch 30 g")).toBeInTheDocument();
  });

  it("shows the new printed packaging item as soon as it is set", async () => {
    api.get
      .mockResolvedValueOnce({ summary, versions: [version("DRAFT")] })
      .mockResolvedValue({ summary: { ...summary, packagingItemId: "pk1" }, versions: [version("DRAFT")] });
    api.setPackagingItem.mockResolvedValue({});
    show();
    await userEvent.click(await screen.findByRole("button", { name: "Change" }));
    await userEvent.click(await screen.findByRole("combobox", { name: "Printed packaging item" }));
    await userEvent.click(await screen.findByRole("option", { name: /PKG-LOKA-30G/ }));
    expect(await screen.findByText("Printed packaging: PKG-LOKA-30G – Loka pouch 30 g")).toBeInTheDocument();
  });
});
