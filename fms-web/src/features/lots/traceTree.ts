import type { LotGraph } from "./types";

export interface TreeNode {
  lotId: string;
  lotNo: string;
  itemId: string;
  status: string;
  /** The work order that joins this lot to its parent line; null for the root. */
  woNo: string | null;
  /** True when the link to the parent line is only possible: the work order mixed several lots. */
  possible: boolean;
  /** SSCC codes of the pallets holding this lot now. */
  pallets: string[];
  children: TreeNode[];
  /** True when the lot is already on the path above it, so it is not expanded again. */
  repeat: boolean;
}

/**
 * Builds the upstream (BACKWARD) or downstream (FORWARD) tree of a lot from a trace graph.
 * Edges point from input lot to output lot: upstream children are the lots feeding a node,
 * downstream children are the lots made from it. A lot seen in a different branch is expanded again;
 * only a lot already on the current path is cut, so a cycle cannot loop.
 */
export function buildTree(graph: LotGraph, rootLotId: string, direction: "FORWARD" | "BACKWARD"): TreeNode {
  const info = new Map(graph.nodes.map((n) => [n.lotId, n]));
  const next = (lotId: string) =>
    graph.edges
      .filter((e) => (direction === "BACKWARD" ? e.toLotId === lotId : e.fromLotId === lotId))
      .map((e) => ({ lotId: direction === "BACKWARD" ? e.fromLotId : e.toLotId, woNo: e.woNo, possible: e.confirmed === false }));

  const build = (lotId: string, woNo: string | null, possible: boolean, path: Set<string>): TreeNode => {
    const n = info.get(lotId);
    const base = { lotId, lotNo: n?.lotNo ?? lotId, itemId: n?.itemId ?? "", status: n?.status ?? "", woNo, possible, pallets: n?.pallets ?? [] };
    if (path.has(lotId)) return { ...base, children: [], repeat: true };
    const onPath = new Set(path).add(lotId);
    return { ...base, children: next(lotId).map((c) => build(c.lotId, c.woNo, c.possible, onPath)), repeat: false };
  };
  return build(rootLotId, null, false, new Set());
}
