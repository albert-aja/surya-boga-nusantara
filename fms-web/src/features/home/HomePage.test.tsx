import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { renderWithProviders } from "../../test/renderWithProviders";

const api = vi.hoisted(() => ({
  lotAttention: vi.fn(), approvalsWaiting: vi.fn(), openNcrs: vi.fn(), outputPlan: vi.fn(),
  oee: vi.fn(), downtimeCauses: vi.fn(), warehouses: vi.fn(), readings: vi.fn(),
}));
vi.mock("./api", () => ({ homeApi: api }));
// jsdom cannot measure SVG; the numbers are checked through each chart's table.
vi.mock("@mui/x-charts/BarChart", () => ({ BarChart: () => <div>bar chart</div> }));
vi.mock("@mui/x-charts/LineChart", () => ({ LineChart: () => <div>line chart</div> }));

import { useAuthStore } from "../../store/authStore";
import HomePage from "./HomePage";

const ALL = ["INV_VIEW", "APPROVAL_VIEW", "REPORT_VIEW", "QC_VIEW", "WO_VIEW", "DOWNTIME_VIEW", "ORG_VIEW", "COLD_VIEW"];

function signIn(permissions: string[], grants = [{ roleCode: "FACTORY_MANAGER", scopeType: "FACTORY" as const, scopeId: "f1", scopeName: "Plant One" }]) {
  useAuthStore.setState({ profile: { id: "1", fullName: "Jane", permissions, grants }, loaded: true });
}

const card = async (name: string) => within(await screen.findByRole("region", { name }));

describe("HomePage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.lotAttention.mockResolvedValue({
      quarantined: 7, expiringSoon: 12,
      lots: [{ id: "l1", itemCode: "NOODLE", lotNo: "LOT-1", status: "QUARANTINE", expiresAt: "2027-03-23T00:00:00Z" }],
    });
    api.approvalsWaiting.mockResolvedValue(3);
    api.openNcrs.mockResolvedValue(2);
    api.outputPlan.mockResolvedValue({
      from: "2026-12-23", to: "2026-12-24",
      rows: [{ date: "2026-12-24", uom: "KG", planned: 900, actual: 840 }, { date: "2026-12-24", uom: "PCS", planned: 10, actual: 0 }],
    });
    api.oee.mockResolvedValue({
      from: "2026-12-18", to: "2026-12-24",
      workstations: [
        { workstationId: "a", workstationName: "Sauce line", dataStatus: "COMPUTED", oeePct: 81.4 },
        { workstationId: "b", workstationName: "Nut line", dataStatus: "INSUFFICIENT_DATA", oeePct: null },
      ],
    });
    api.downtimeCauses.mockResolvedValue([{ code: "CHGO", name: "Changeover", planned: true, minutes: 42 }]);
    api.warehouses.mockResolvedValue([
      { id: "w1", factoryId: "f1", name: "Dry store", type: "GENERAL" },
      { id: "w2", factoryId: "f1", name: "Cold room 2", type: "COLD" },
    ]);
    api.readings.mockResolvedValue({ truncated: false, readings: [{ measuredAt: "2026-12-24T03:00:00Z", tempC: 3.5 }] });
    signIn(ALL);
  });

  it("shows what needs attention with links to each place", async () => {
    renderWithProviders(<HomePage />);
    expect(await screen.findByRole("link", { name: /7\s*Quarantined lots/ })).toHaveAttribute("href", "/lots");
    expect(screen.getByRole("link", { name: /12\s*Expiring in 14 days/ })).toHaveAttribute("href", "/lots");
    expect(screen.getByRole("link", { name: /3\s*Approvals waiting/ })).toHaveAttribute("href", "/approvals");
    expect(screen.getByRole("link", { name: /2\s*Open NCRs/ })).toHaveAttribute("href", "/quality/ncr");
    expect(screen.getByRole("link", { name: "LOT-1" })).toHaveAttribute("href", "/lots/l1");
  });

  it("offers the numbers of each chart as a table, filling days with nothing as zero", async () => {
    renderWithProviders(<HomePage />);
    const output = await card("Output against plan");
    await userEvent.click(await output.findByRole("button", { name: "Show table" }));
    expect(output.getByRole("row", { name: "2026-12-23 0 0" })).toBeInTheDocument();
    expect(output.getByRole("row", { name: "2026-12-24 900 840" })).toBeInTheDocument();
    await userEvent.click(output.getByRole("button", { name: "PCS" }));
    expect(output.getByRole("row", { name: "2026-12-24 10 0" })).toBeInTheDocument();

    const causes = await card("Downtime by cause");
    await userEvent.click(await causes.findByRole("button", { name: "Show table" }));
    expect(causes.getByRole("row", { name: "Changeover (planned) 42" })).toBeInTheDocument();

    const cold = await card("Cold room temperature");
    expect(cold.getByRole("combobox")).toHaveTextContent("Cold room 2");
    await userEvent.click(await cold.findByRole("button", { name: "Show table" }));
    expect(cold.getByRole("row", { name: /3\.5/ })).toBeInTheDocument();
  });

  it("charts only lines with enough data and says how many were left out", async () => {
    renderWithProviders(<HomePage />);
    const oee = await card("OEE by line");
    expect(await oee.findByText(/1 line without enough data/)).toBeInTheDocument();
    await userEvent.click(oee.getByRole("button", { name: "Show table" }));
    expect(oee.getByRole("row", { name: "Sauce line 81.4" })).toBeInTheDocument();
    expect(oee.queryByRole("row", { name: /Nut line/ })).not.toBeInTheDocument();
  });

  it("shows only what the user may see and asks for nothing else", async () => {
    signIn(["INV_VIEW"]);
    renderWithProviders(<HomePage />);
    expect(await screen.findByRole("link", { name: /Quarantined lots/ })).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "OEE by line" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Open NCRs/ })).not.toBeInTheDocument();
    for (const call of [api.approvalsWaiting, api.openNcrs, api.outputPlan, api.oee, api.downtimeCauses, api.warehouses, api.readings]) {
      expect(call).not.toHaveBeenCalled();
    }
  });

  it("says when there is nothing to chart and when loading failed", async () => {
    api.downtimeCauses.mockResolvedValue([]);
    api.oee.mockRejectedValue(new Error("boom"));
    renderWithProviders(<HomePage />);
    expect(await (await card("Downtime by cause")).findByText("No downtime in the last 7 days")).toBeInTheDocument();
    expect(await (await card("OEE by line")).findByText("Could not load this chart")).toBeInTheDocument();
  });

  it("summarises the user's access in plain words", async () => {
    renderWithProviders(<HomePage />);
    expect(await screen.findByText(/Factory manager · Plant One/)).toBeInTheDocument();
  });

  it("explains when the user has no active grants", async () => {
    signIn([], []);
    renderWithProviders(<HomePage />);
    expect(await screen.findByText(/no active access/i)).toBeInTheDocument();
  });
});
