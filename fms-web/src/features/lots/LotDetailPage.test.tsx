import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const get = vi.fn();
const checks = vi.fn();
const overrideHold = vi.fn();
const graph = vi.fn();

vi.mock("../packaging/LotArtSection", () => ({ default: ({ lotId }: { lotId: string }) => <div>art of {lotId}</div> }));
vi.mock("../packing/PackReleaseTab", () => ({ default: ({ lot }: { lot: { header: { lotNo: string } } }) => <div>pack and release of {lot.header.lotNo}</div> }));
vi.mock("./api", () => ({
  lotsApi: {
    get: (id: string) => get(id),
    checks: (id: string) => checks(id),
    graph: (id: string, d: string) => graph(id, d),
    overrideHold: (id: string, reason: string, key: string) => overrideHold(id, reason, key),
  },
}));

import { useAuthStore } from "../../store/authStore";
import { renderWithProviders } from "../../test/renderWithProviders";
import LotDetailPage from "./LotDetailPage";

function as(permissions: string[]) {
  useAuthStore.setState({ profile: { id: "u", fullName: "U", permissions, orgWidePermissions: [], grants: [] }, loaded: true });
}

const header = {
  id: "l1", itemId: "i1", itemCode: "RM-FLOUR", itemName: "Wheat flour", lotNo: "LOT-001", supplierLotNo: null,
  manufacturedAt: "2026-12-01T00:00:00Z", expiresAt: "2027-06-01T00:00:00Z", origin: "RECEIPT", status: "AVAILABLE",
};
const detail = {
  header,
  compliance: { halalRequired: true, qaReleaseRequired: false, bpomRegNo: "MD 123" },
  stock: [], producedBy: [], openFlags: [], holds: [],
};

const render = () => renderWithProviders(<LotDetailPage />, { path: "/lots/:id", url: "/lots/l1" });

describe("LotDetailPage", () => {
  beforeEach(() => {
    as(["TRACE_VIEW"]);
    get.mockReset().mockResolvedValue(detail);
    checks.mockReset().mockResolvedValue([]);
    graph.mockReset().mockResolvedValue({ nodes: [], edges: [], truncated: false });
    overrideHold.mockReset().mockResolvedValue({});
  });

  it("shows the header, BPOM number, Halal and a blocking open flag", async () => {
    get.mockResolvedValue({
      ...detail,
      openFlags: [{ code: "UNDER_SALTED_SPOILAGE_RISK", severity: "BLOCK", ruleCode: "BRINE", traceId: "t1", subjectType: "LOT" }],
    });
    render();
    expect(await screen.findByText("LOT-001")).toBeInTheDocument();
    expect(screen.getByText(/RM-FLOUR/)).toBeInTheDocument();
    expect(screen.getByText("BPOM MD 123")).toBeInTheDocument();
    expect(screen.getByText("Halal required")).toBeInTheDocument();
    expect(screen.getByLabelText(/\(blocks\)$/)).toBeInTheDocument();
  });

  it("shows the packaging art section for the lot", async () => {
    render();
    expect(await screen.findByText("art of l1")).toBeInTheDocument();
  });

  it("shows empty sections for a fresh lot", async () => {
    render();
    expect(await screen.findByText("No open flags")).toBeInTheDocument();
    expect(await screen.findByText("No checks yet")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("tab", { name: "Holds" }));
    expect(screen.getByText("No holds")).toBeInTheDocument();
  });

  it("says the checks could not be loaded instead of saying there are none", async () => {
    checks.mockRejectedValue(new Error("boom"));
    render();
    expect(await screen.findByRole("alert")).toHaveTextContent("Could not load checks");
    expect(screen.queryByText("No checks yet")).not.toBeInTheDocument();
  });

  it("expands a check to show its metrics", async () => {
    checks.mockResolvedValue([{
      traceId: "t1", ruleCode: "BRINE", subjectType: "LOT", subjectId: "l1", profileVersion: 1,
      deviceTime: "2026-12-18T10:00:00Z", serverReceivedAt: "2026-12-18T10:00:01Z",
      inputs: { saltMassKg: 1.9 }, metrics: { saltPct: 2.1 },
      flags: [{ code: "UNDER_SALTED_SPOILAGE_RISK", severity: "BLOCK" }],
    }]);
    render();
    await userEvent.click(await screen.findByText("BRINE"));
    expect(await screen.findByText("saltPct")).toBeInTheDocument();
    expect(screen.getByText("2.1")).toBeInTheDocument();
    expect(screen.getByText("saltMassKg")).toBeInTheDocument();
  });

  describe("holds", () => {
    const complianceHold = { kind: "COMPLIANCE", refId: "l1", refNo: null, factoryId: "f1", status: "OPEN", codes: ["HALAL_CERT_MISSING"], overridable: true };

    it("hides Override without HALAL_OVERRIDE and shows it with", async () => {
      get.mockResolvedValue({ ...detail, holds: [complianceHold] });
      const { unmount } = render();
      await userEvent.click(await screen.findByRole("tab", { name: "Holds" }));
      expect(await screen.findByText("Halal certificate missing")).toBeInTheDocument();
      expect(screen.queryByRole("button", { name: "Override" })).not.toBeInTheDocument();
      unmount();
      as(["TRACE_VIEW", "HALAL_OVERRIDE"]);
      render();
      await userEvent.click(await screen.findByRole("tab", { name: "Holds" }));
      expect(await screen.findByRole("button", { name: "Override" })).toBeInTheDocument();
    });

    it("refuses a blank reason and sends a real one with an idempotency key", async () => {
      as(["TRACE_VIEW", "HALAL_OVERRIDE"]);
      get.mockResolvedValue({ ...detail, holds: [complianceHold] });
      render();
      await userEvent.click(await screen.findByRole("tab", { name: "Holds" }));
      await userEvent.click(await screen.findByRole("button", { name: "Override" }));
      await userEvent.type(screen.getByLabelText(/Reason/), "   ");
      await userEvent.click(screen.getByRole("button", { name: "Confirm override" }));
      expect(await screen.findByText("Give a reason")).toBeInTheDocument();
      expect(overrideHold).not.toHaveBeenCalled();
      await userEvent.clear(screen.getByLabelText(/Reason/));
      await userEvent.type(screen.getByLabelText(/Reason/), "Certificate renewal in progress");
      await userEvent.click(screen.getByRole("button", { name: "Confirm override" }));
      await vi.waitFor(() => expect(overrideHold).toHaveBeenCalledTimes(1));
      expect(overrideHold).toHaveBeenCalledWith("l1", "Certificate renewal in progress", expect.stringMatching(/^[0-9a-f-]{36}$/));
    });

    it("links an inspection hold to the inspection and gives lot status holds no link", async () => {
      get.mockResolvedValue({
        ...detail,
        holds: [
          { kind: "INSPECTION", refId: "i1", refNo: "INS-1", factoryId: "f1", status: "FAILED", codes: [], overridable: false },
          { kind: "LOT_STATUS", refId: "l1", refNo: "LOT-001", factoryId: null, status: "QUARANTINE", codes: [], overridable: false },
        ],
      });
      render();
      await userEvent.click(await screen.findByRole("tab", { name: "Holds" }));
      expect(await screen.findByRole("link", { name: "INS-1" })).toHaveAttribute("href", "/quality/inspections/i1");
      expect(screen.queryByRole("link", { name: "LOT-001" })).not.toBeInTheDocument();
    });
  });

  it("has the pack and release tab only for people who check or release", async () => {
    get.mockResolvedValue(detail);
    checks.mockResolvedValue([]);
    as(["QC_VIEW"]);
    const first = render();
    await screen.findByText("LOT-001");
    expect(screen.queryByRole("tab", { name: "Pack & release" })).not.toBeInTheDocument();
    first.unmount();
    as(["PACK_CHECK"]);
    render();
    await userEvent.click(await screen.findByRole("tab", { name: "Pack & release" }));
    expect(screen.getByText("pack and release of LOT-001")).toBeInTheDocument();
  });
});
