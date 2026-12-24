import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ list: vi.fn(), create: vi.fn(), update: vi.fn(), submit: vi.fn(), approve: vi.fn(), reject: vi.fn(), retire: vi.fn() }));
vi.mock("./api", () => ({ packagingApi: { profiles: api } }));
vi.mock("../org/api", () => ({ orgApi: { factories: vi.fn().mockResolvedValue([{ id: "f1", name: "Tangerang" }]) } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import { useAuthStore } from "../../store/authStore";
import PlantProfilesPage from "./PlantProfilesPage";

function as(id: string, orgWide: string[]) {
  useAuthStore.setState({ profile: { id, fullName: "U", permissions: ["PACKAGING_VIEW", ...orgWide], orgWidePermissions: orgWide, grants: [] }, loaded: true });
}
const profile = (status: string, over: object = {}) => ({
  id: "p1", factoryId: "f1", plantCode: "TNG", versionNo: 1, status, sample: false, companyName: "PT Surya Boga Nusantara", addressLines: ["Jl. Satu"],
  halalCertId: "H-1", sharedLineAllergens: { id: "susu" }, effectiveFrom: "2026-12-23", createdBy: "author", submittedBy: status === "DRAFT" ? null : "author",
  approvedBy: null, decidedAt: null, decisionNote: null, ...over,
});
const row = async () => (await screen.findByText("TNG")).closest("tr") as HTMLElement;
const button = (name: string) => screen.queryByRole("button", { name });

describe("PlantProfilesPage", () => {
  beforeEach(() => {
    for (const f of Object.values(api)) f.mockReset().mockResolvedValue({});
    api.list.mockResolvedValue([profile("DRAFT")]);
    as("author", ["PACKAGING_MANAGE"]);
  });

  it("lists profiles with factory, code, status and the approval note", async () => {
    renderWithProviders(<PlantProfilesPage />);
    const r = await row();
    await waitFor(() => expect(r).toHaveTextContent("Tangerang"));
    expect(r).toHaveTextContent("Draft");
    expect(screen.getByText("A wrong address or Halal ID is a regulatory error: changes need approval.")).toBeInTheDocument();
  });

  it("shows New profile only with organization-wide PACKAGING_MANAGE", async () => {
    as("x", []);
    const first = renderWithProviders(<PlantProfilesPage />);
    await row();
    expect(button("New profile")).not.toBeInTheDocument();
    first.unmount();
    as("x", ["PACKAGING_MANAGE"]);
    renderWithProviders(<PlantProfilesPage />);
    expect(await screen.findByRole("button", { name: "New profile" })).toBeInTheDocument();
  });

  it("creates a profile with an upper-case plant code of at most 8 letters", async () => {
    renderWithProviders(<PlantProfilesPage />);
    await userEvent.click(await screen.findByRole("button", { name: "New profile" }));
    const dialog = screen.getByRole("dialog");
    const save = within(dialog).getByRole("button", { name: "Save draft" });
    expect(save).toBeDisabled();
    await userEvent.click(within(dialog).getByRole("combobox", { name: "Factory" }));
    await userEvent.click(await screen.findByRole("option", { name: "Tangerang" }));
    const code = within(dialog).getByLabelText("Plant code");
    await userEvent.type(code, "tng");
    expect(code).toHaveValue("TNG");
    expect(code).toHaveAttribute("maxlength", "8");
    await userEvent.type(within(dialog).getByLabelText("Address line 2"), "Kawasan");
    await userEvent.click(save);
    await waitFor(() => expect(api.create).toHaveBeenCalledTimes(1));
    expect(api.create.mock.calls[0][0]).toMatchObject({ factoryId: "f1", plantCode: "TNG", sample: false, addressLines: ["Kawasan"] });
  });

  it("edits a draft, keeping its sample flag", async () => {
    api.list.mockResolvedValue([profile("DRAFT", { sample: true })]);
    renderWithProviders(<PlantProfilesPage />);
    await row();
    await userEvent.click(screen.getByRole("button", { name: "Edit" }));
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(api.update).toHaveBeenCalledWith("p1", expect.objectContaining({ sample: true, addressLines: ["Jl. Satu"] })));
  });

  it("lets the author submit and shows why a submit is refused", async () => {
    api.submit.mockRejectedValue({ response: { data: { message: "Plant print profile is incomplete: halal_cert_id" } } });
    renderWithProviders(<PlantProfilesPage />);
    await row();
    await userEvent.click(screen.getByRole("button", { name: "Submit" }));
    expect(await screen.findByText("Plant print profile is incomplete: halal_cert_id")).toBeInTheDocument();
    expect(button("Approve")).not.toBeInTheDocument();
  });

  it("lets another approver decide, not the submitter, and shows a code clash", async () => {
    api.list.mockResolvedValue([profile("IN_REVIEW")]);
    as("author", ["PACKAGING_APPROVE"]);
    const first = renderWithProviders(<PlantProfilesPage />);
    await row();
    expect(button("Approve")).not.toBeInTheDocument();
    first.unmount();
    as("boss", ["PACKAGING_APPROVE"]);
    api.approve.mockRejectedValue({ response: { status: 409, data: { message: "Plant code TNG is already in use" } } });
    renderWithProviders(<PlantProfilesPage />);
    await row();
    expect(button("Reject")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Approve" }));
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Confirm approve" }));
    expect(await screen.findByText("Plant code TNG is already in use")).toBeInTheDocument();
  });

  it("offers Retire on an active profile only", async () => {
    api.list.mockResolvedValue([profile("ACTIVE")]);
    as("boss", ["PACKAGING_APPROVE"]);
    renderWithProviders(<PlantProfilesPage />);
    await row();
    await userEvent.click(screen.getByRole("button", { name: "Retire" }));
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Confirm retire" }));
    await waitFor(() => expect(api.retire).toHaveBeenCalledWith("p1", undefined));
  });

  it("lets a viewer read every value of a profile", async () => {
    as("x", []);
    renderWithProviders(<PlantProfilesPage />);
    await userEvent.click(within(await row()).getByRole("button", { name: "View" }));
    const dialog = screen.getByRole("dialog");
    for (const value of ["PT Surya Boga Nusantara", "Jl. Satu", "H-1", "susu"]) expect(dialog).toHaveTextContent(value);
  });

  it("shows the values to the approver inside the approve dialog", async () => {
    api.list.mockResolvedValue([profile("IN_REVIEW")]);
    as("approver", ["PACKAGING_APPROVE"]);
    renderWithProviders(<PlantProfilesPage />);
    await userEvent.click(within(await row()).getByRole("button", { name: "Approve" }));
    const dialog = screen.getByRole("dialog");
    for (const value of ["PT Surya Boga Nusantara", "Jl. Satu", "H-1", "susu"]) expect(dialog).toHaveTextContent(value);
  });
});
