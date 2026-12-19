import { apiClient } from "../../lib/apiClient";
import type { CheckRow, LotDetail, LotGraph, LotRow } from "./types";

export const lotsApi = {
  list: (params: { itemId?: string; page?: number } = {}) =>
    apiClient.get<LotRow[]>("/api/v1/stock/lots", { params }).then((r) => r.data),
  get: (id: string) => apiClient.get<LotDetail>(`/api/v1/lots/${id}`).then((r) => r.data),
  checks: (id: string, limit = 50) =>
    apiClient.get<CheckRow[]>(`/api/v1/lots/${id}/checks`, { params: { limit } }).then((r) => r.data),
  graph: (id: string, direction: "FORWARD" | "BACKWARD") =>
    apiClient.get<LotGraph>(`/api/v1/trace/lots/${id}/graph`, { params: { direction } }).then((r) => r.data),
  overrideHold: (lotId: string, reason: string, idempotencyKey: string) =>
    apiClient
      .post(`/api/v1/compliance/lot-holds/${lotId}/override`, { reason }, { headers: { "Idempotency-Key": idempotencyKey } })
      .then((r) => r.data),
};
