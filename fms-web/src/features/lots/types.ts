import type { Flag } from "../../components/flags/types";

/** A row of GET /api/v1/stock/lots. */
export interface LotRow {
  id: string;
  itemId: string;
  itemCode: string;
  lotNo: string;
  manufacturedAt: string | null;
  expiresAt: string | null;
  status: string;
}

export interface OpenFlag extends Flag {
  ruleCode: string;
  traceId: string;
  subjectType: string;
}

export interface LotHeader {
  id: string;
  itemId: string;
  itemCode: string | null;
  itemName: string | null;
  lotNo: string;
  supplierLotNo: string | null;
  manufacturedAt: string | null;
  expiresAt: string | null;
  origin: string;
  status: string;
}

export interface LotHold {
  kind: "COMPLIANCE" | "LOT_STATUS" | "INSPECTION" | "RECALL";
  refId: string;
  refNo: string | null;
  factoryId: string | null;
  status: string;
  codes: string[];
  overridable: boolean;
}

export interface LotDetail {
  header: LotHeader;
  compliance: { halalRequired: boolean; qaReleaseRequired: boolean; bpomRegNo: string | null };
  stock: { factoryId: string; warehouseId: string; binId: string | null; qty: number }[];
  producedBy: { woId: string; woNo: string; factoryId: string }[];
  openFlags: OpenFlag[];
  holds: LotHold[];
}

export interface CheckRow {
  traceId: string;
  ruleCode: string;
  subjectType: string;
  subjectId: string;
  profileVersion: number;
  deviceTime: string | null;
  serverReceivedAt: string | null;
  inputs: Record<string, unknown> | null;
  metrics: Record<string, unknown> | null;
  flags: Flag[];
}

/** Mirrors the backend LotLineage.Graph. Edges point from input lot to output lot. */
export interface LotGraph {
  nodes: { lotId: string; itemId: string; lotNo: string; status: string; origin: string; depth: number; role: string; pallets?: string[] }[];
  edges: { fromLotId: string; toLotId: string; woId: string; woNo: string; factoryId: string; confirmed?: boolean }[];
  truncated: boolean;
}
