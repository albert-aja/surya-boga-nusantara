import { describe, expect, it } from "vitest";
import { buildTree } from "./traceTree";
import type { LotGraph } from "./types";

const node = (lotId: string, lotNo: string) => ({ lotId, itemId: "i", lotNo, status: "AVAILABLE", origin: "PRODUCTION", depth: 0, role: "SEED" });
const edge = (from: string, to: string, woNo: string) => ({ fromLotId: from, toLotId: to, woId: `w-${woNo}`, woNo, factoryId: "f" });

const chain: LotGraph = {
  nodes: [node("flour", "FLOUR"), node("dough", "DOUGH"), node("wafer", "WAFER")],
  edges: [edge("flour", "dough", "WO-1"), edge("dough", "wafer", "WO-2")],
  truncated: false,
};

describe("buildTree", () => {
  it("builds the upstream chain from a finished lot", () => {
    const t = buildTree(chain, "wafer", "BACKWARD");
    expect(t.lotNo).toBe("WAFER");
    expect(t.woNo).toBeNull();
    expect(t.children).toHaveLength(1);
    expect(t.children[0]).toMatchObject({ lotNo: "DOUGH", woNo: "WO-2" });
    expect(t.children[0].children[0]).toMatchObject({ lotNo: "FLOUR", woNo: "WO-1", children: [] });
  });

  it("builds the downstream chain from a raw lot", () => {
    const t = buildTree(chain, "flour", "FORWARD");
    expect(t.children[0]).toMatchObject({ lotNo: "DOUGH", woNo: "WO-1" });
    expect(t.children[0].children[0]).toMatchObject({ lotNo: "WAFER", woNo: "WO-2" });
  });

  it("shows a shared input under each branch that used it", () => {
    const g: LotGraph = {
      nodes: [node("flour", "FLOUR"), node("d1", "D1"), node("d2", "D2"), node("wafer", "WAFER")],
      edges: [edge("flour", "d1", "WO-1"), edge("flour", "d2", "WO-2"), edge("d1", "wafer", "WO-3"), edge("d2", "wafer", "WO-3")],
      truncated: false,
    };
    const t = buildTree(g, "wafer", "BACKWARD");
    expect(t.children.map((c) => c.lotNo)).toEqual(["D1", "D2"]);
    expect(t.children.map((c) => c.children[0].lotNo)).toEqual(["FLOUR", "FLOUR"]);
    expect(t.children.every((c) => !c.children[0].repeat)).toBe(true);
  });

  it("marks a lot already on the path and stops there", () => {
    const g: LotGraph = {
      nodes: [node("a", "A"), node("b", "B")],
      edges: [edge("a", "b", "WO-1"), edge("b", "a", "WO-2")],
      truncated: false,
    };
    const t = buildTree(g, "a", "BACKWARD");
    expect(t.children[0]).toMatchObject({ lotNo: "B", repeat: false });
    expect(t.children[0].children[0]).toMatchObject({ lotNo: "A", repeat: true, children: [] });
  });

  it("is just the root for a lot with no edges, using the id when the graph lacks the node", () => {
    const t = buildTree({ nodes: [], edges: [], truncated: false }, "lonely", "BACKWARD");
    expect(t).toMatchObject({ lotId: "lonely", children: [], repeat: false });
  });
});
