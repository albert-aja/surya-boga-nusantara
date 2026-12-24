import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ proof: vi.fn(), profiles: vi.fn() }));
vi.mock("./api", () => ({ packagingApi: { specs: { proof: api.proof }, profiles: { list: api.profiles } } }));
vi.mock("../org/api", () => ({
  orgApi: { factories: vi.fn().mockResolvedValue([{ id: "f1", name: "Tangerang" }, { id: "f2", name: "Ngawi" }]) },
}));

import { renderWithProviders } from "../../test/renderWithProviders";
import SpecProofPanel from "./SpecProofPanel";
import type { ProofPayload } from "./types";

const fixture = JSON.parse(readFileSync(resolve(import.meta.dirname, "../../../../docs/domain/flatprint-proof.example.json"), "utf8")) as ProofPayload;
const proof = (over: Partial<ProofPayload> = {}): ProofPayload => ({ ...fixture, sample: false, ...over });
const profile = (factoryId: string, plantCode: string, status = "ACTIVE") => ({ id: `p-${factoryId}`, factoryId, plantCode, status });
const refused = { response: { status: 422, data: { code: "PLANT_PRINT_PROFILE_MISSING", message: "The factory has no active plant print profile" } } };
const plates = (c: HTMLElement) => c.querySelectorAll("img.fp-plate").length;
const chooseFactory = async (name: RegExp) => {
  await userEvent.click(screen.getByRole("combobox", { name: "Plant" }));
  await userEvent.click(await screen.findByRole("option", { name }));
};

describe("SpecProofPanel", () => {
  beforeEach(() => {
    api.profiles.mockReset().mockResolvedValue([profile("f1", "TNG"), profile("f2", "NGW"), profile("f3", "SMK", "DRAFT")]);
    api.proof.mockReset().mockResolvedValue(proof());
  });

  it("draws the server's proof for the first active plant", async () => {
    const view = renderWithProviders(<SpecProofPanel specId="s1" versionNo={2} />);
    await waitFor(() => expect(plates(view.container)).toBeGreaterThan(0));
    expect(api.proof).toHaveBeenCalledWith("s1", 2, { factoryId: "f1" });
    expect(view.container).toHaveTextContent("Tangerang 15710");
    expect(screen.getByRole("combobox", { name: "Plant" })).toHaveTextContent("TNG – Tangerang");
  });

  it("says a draft proof is not for press", async () => {
    api.proof.mockResolvedValue(proof({ spec_status: "DRAFT" }));
    renderWithProviders(<SpecProofPanel specId="s1" versionNo={2} />);
    expect(await screen.findByText("Draft — not for press.")).toBeInTheDocument();
    expect(screen.queryByText(/sample data — not/i)).not.toBeInTheDocument();
  });

  it("says an active sample spec is sample data and never calls it approved", async () => {
    api.proof.mockResolvedValue(proof({ spec_status: "ACTIVE", sample: true }));
    const view = renderWithProviders(<SpecProofPanel specId="s1" versionNo={1} />);
    expect(await screen.findByText(/sample data — not real regulatory values/i)).toBeInTheDocument();
    expect(view.container).not.toHaveTextContent(/approved/i);
  });

  it("shows the server's refusal and draws nothing", async () => {
    api.proof.mockRejectedValue(refused);
    const view = renderWithProviders(<SpecProofPanel specId="s1" versionNo={2} />);
    expect(await screen.findByText("The factory has no active plant print profile")).toBeInTheDocument();
    expect(plates(view.container)).toBe(0);
    expect(screen.getByRole("button", { name: "Print" })).toBeDisabled();
  });

  it("never keeps the first plant's proof while the next one loads or after it is refused", async () => {
    let fail!: (e: unknown) => void;
    const view = renderWithProviders(<SpecProofPanel specId="s1" versionNo={2} />);
    await waitFor(() => expect(plates(view.container)).toBeGreaterThan(0));
    api.proof.mockReturnValue(new Promise((_r, reject) => { fail = reject; }));
    await chooseFactory(/NGW/);
    expect(await screen.findByText("Loading proof…")).toBeInTheDocument();
    expect(plates(view.container)).toBe(0);
    expect(view.container).not.toHaveTextContent("Tangerang 15710");
    fail(refused);
    expect(await screen.findByText("The factory has no active plant print profile")).toBeInTheDocument();
    expect(plates(view.container)).toBe(0);
  });

  it("asks for no proof when there is no active plant profile", async () => {
    api.profiles.mockResolvedValue([profile("f1", "TNG", "DRAFT")]);
    renderWithProviders(<SpecProofPanel specId="s1" versionNo={2} />);
    expect(await screen.findByText("No active plant print profile yet.")).toBeInTheDocument();
    expect(api.proof).not.toHaveBeenCalled();
  });

  it("does not claim a fixed plant has no profile when this user just cannot see it", async () => {
    renderWithProviders(<SpecProofPanel specId="s1" versionNo={2} factoryId="f9" />);
    expect(await screen.findByText("You cannot see an active print profile for that plant.")).toBeInTheDocument();
    expect(api.proof).not.toHaveBeenCalled();
  });

  it("leaves the inkjet window blank in press mode", async () => {
    const view = renderWithProviders(<SpecProofPanel specId="s1" versionNo={2} />);
    await waitFor(() => expect(view.container).toHaveTextContent("TNG 21DEC26 SAMPLE"));
    await userEvent.click(screen.getByRole("button", { name: "Press" }));
    expect(view.container).not.toHaveTextContent("TNG 21DEC26 SAMPLE");
  });
});
