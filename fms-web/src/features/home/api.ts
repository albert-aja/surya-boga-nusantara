import { apiClient } from "../../lib/apiClient";
import { reportsApi } from "../reports/api";

export interface AttentionLot { id: string; itemCode: string; lotNo: string; status: string; expiresAt: string | null }
export interface LotAttention { quarantined: number; expiringSoon: number; lots: AttentionLot[] }
export interface OutputPlanRow { date: string; uom: string; planned: number; actual: number }
export interface OutputPlan { from: string; to: string; rows: OutputPlanRow[] }
export interface DowntimeCause { code: string; name: string; planned: boolean; minutes: number }
export interface Warehouse { id: string; factoryId: string; name: string; type: string | null }
export interface Readings { truncated: boolean; readings: { measuredAt: string; tempC: number }[] }

const get = <T>(url: string, params?: object) => apiClient.get<T>(url, { params }).then((r) => r.data);

export const homeApi = {
  lotAttention: () => get<LotAttention>("/api/v1/stock/lot-attention", { days: 14 }),
  approvalsWaiting: () =>
    apiClient.get<unknown[]>("/api/v1/approvals/inbox", { params: { size: 1 } })
      .then((r) => Number(r.headers["x-total-count"] ?? r.data.length)),
  openNcrs: () => reportsApi.quality().then((r) => r.openNcrCount),
  outputPlan: () => get<OutputPlan>("/api/v1/reports/output-plan", { days: 7 }),
  oee: (from: string, to: string) => reportsApi.oee({ from, to }),
  downtimeCauses: () => get<DowntimeCause[]>("/api/v1/reports/downtime-causes", { days: 7 }),
  warehouses: () => get<Warehouse[]>("/api/v1/warehouses"),
  readings: (warehouseId: string, factoryId: string, from: string, to: string) =>
    get<Readings>(`/api/v1/cold-chain/warehouses/${warehouseId}/readings`, { factoryId, from, to }),
};
