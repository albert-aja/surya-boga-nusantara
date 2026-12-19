import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const graph = vi.fn();
vi.mock("./api", () => ({ lotsApi: { graph: (id: string, d: string) => graph(id, d) } }));

import { renderWithProviders } from "../../test/renderWithProviders";
import LotTraceTab from "./LotTraceTab";
import type { LotGraph } from "./types";

const node = (lotId: string, lotNo: string) => ({ lotId, itemId: "i", lotNo, status: "AVAILABLE", origin: "PRODUCTION", depth: 0, role: "SEED" });
const backward: LotGraph = {
  nodes: [node("wafer", "WAFER-1"), node("dough", "DOUGH-1"), node("flour", "FLOUR-1")],
  edges: [
    { fromLotId: "dough", toLotId: "wafer", woId: "w2", woNo: "WO-2", factoryId: "f" },
    { fromLotId: "flour", toLotId: "dough", woId: "w1", woNo: "WO-1", factoryId: "f" },
  ],
  truncated: false,
};

const render = () => renderWithProviders(<LotTraceTab lotId="wafer" lotNo="WAFER-1" />);

describe("LotTraceTab", () => {
  beforeEach(() => {
    graph.mockReset().mockResolvedValue(backward);
  });

  it("shows what the lot was made from, with links to the other lots", async () => {
    render();
    expect(await screen.findByRole("link", { name: "DOUGH-1" })).toHaveAttribute("href", "/lots/dough");
    expect(screen.getByRole("link", { name: "FLOUR-1" })).toHaveAttribute("href", "/lots/flour");
    expect(screen.getByText("via WO-2")).toBeInTheDocument();
    expect(graph).toHaveBeenCalledWith("wafer", "BACKWARD");
    expect(screen.queryByRole("link", { name: "WAFER-1" })).not.toBeInTheDocument();
  });

  it("loads the other direction when toggled", async () => {
    render();
    await screen.findByRole("link", { name: "DOUGH-1" });
    graph.mockResolvedValue({ nodes: [node("wafer", "WAFER-1")], edges: [], truncated: false });
    await userEvent.click(screen.getByRole("button", { name: "Used in" }));
    await vi.waitFor(() => expect(graph).toHaveBeenCalledWith("wafer", "FORWARD"));
    expect(await screen.findByText("Not used in any other lot")).toBeInTheDocument();
  });

  it("says when the graph was cut", async () => {
    graph.mockResolvedValue({ ...backward, truncated: true });
    render();
    expect(await screen.findByText(/Graph cut at depth 5/)).toBeInTheDocument();
  });

  it("shows only the lot itself when it has no links", async () => {
    graph.mockResolvedValue({ nodes: [node("wafer", "WAFER-1")], edges: [], truncated: false });
    render();
    expect(await screen.findByText("WAFER-1")).toBeInTheDocument();
    expect(screen.getByText("Made from no other lot")).toBeInTheDocument();
    expect(screen.queryAllByRole("link")).toHaveLength(0);
  });

  it("says the trace could not be loaded", async () => {
    graph.mockRejectedValue(new Error("boom"));
    render();
    expect(await screen.findByRole("alert")).toHaveTextContent("Could not load the trace");
  });
});
