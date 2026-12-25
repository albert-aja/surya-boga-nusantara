import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ eligibility: vi.fn(), release: vi.fn() }));
vi.mock("./api", () => ({ packingApi: { qa: api } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import QaReleaseCard from "./QaReleaseCard";

const show = (status = "QUARANTINE") => renderWithProviders(<QaReleaseCard lotId="l1" factoryId="fa" status={status} />);
const button = () => screen.getByRole("button", { name: "Release lot" });
const note = () => screen.getByLabelText("Release note");

describe("QaReleaseCard", () => {
  beforeEach(() => {
    api.eligibility.mockReset().mockResolvedValue({ blockers: [] });
    api.release.mockReset().mockResolvedValue({ lotId: "l1", status: "AVAILABLE" });
  });

  it("keeps release disabled while blockers remain", async () => {
    api.eligibility.mockResolvedValue({ blockers: [{ code: "PACK_CHECK_REQUIRED", message: "A PACKAGING_MATCH check is required before release" }] });
    show();
    expect(await screen.findByText("A PACKAGING_MATCH check is required before release")).toBeInTheDocument();
    await userEvent.type(note(), "checked on the line");
    expect(button()).toBeDisabled();
  });

  it("releases with a note of ten characters", async () => {
    show();
    await screen.findByText("Ready to release.");
    await userEvent.type(note(), "too short");
    expect(button()).toBeDisabled();
    await userEvent.type(note(), " no more");
    await userEvent.click(button());
    await waitFor(() => expect(api.release).toHaveBeenCalledWith("l1", { factoryId: "fa", note: "too short no more" }, expect.any(String)));
  });

  it("shows a blocker that appears on submit", async () => {
    api.eligibility.mockResolvedValueOnce({ blockers: [] }).mockResolvedValue({ blockers: [{ code: "PACK_CHECK_STALE", message: "The check is out of date" }] });
    api.release.mockRejectedValue({ response: { data: { message: "The PACKAGING_MATCH check is out of date; check the line again" } } });
    show();
    await screen.findByText("Ready to release.");
    await userEvent.type(note(), "checked on the line");
    await userEvent.click(button());
    expect(await screen.findByText("The PACKAGING_MATCH check is out of date; check the line again")).toBeInTheDocument();
    expect(await screen.findByText("The check is out of date")).toBeInTheDocument();
  });

  it("says so for a lot that is not waiting", async () => {
    show("AVAILABLE");
    expect(screen.getByText("This lot is not waiting for release (status is AVAILABLE).")).toBeInTheDocument();
    expect(api.eligibility).not.toHaveBeenCalled();
  });
});
