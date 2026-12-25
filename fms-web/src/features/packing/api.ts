import { apiClient } from "../../lib/apiClient";
import type { Blocker, MapInput, MatchInput, MatchView, NetWeightInput, PackCheck } from "./types";

const base = (lotId: string) => `/api/v1/packing/lots/${lotId}`;
const keyed = (key: string) => ({ headers: { "Idempotency-Key": key } });

export const packingApi = {
  netWeight: (lotId: string, body: NetWeightInput, key: string) =>
    apiClient.post<PackCheck>(`${base(lotId)}/checks/net-weight`, body, keyed(key)).then((r) => r.data),
  map: (lotId: string, body: MapInput, key: string) => apiClient.post<PackCheck>(`${base(lotId)}/checks/map`, body, keyed(key)).then((r) => r.data),
  match: {
    get: (lotId: string, factoryId: string) => apiClient.get<MatchView>(`${base(lotId)}/packaging-match`, { params: { factoryId } }).then((r) => r.data),
    check: (lotId: string, body: MatchInput, key: string) =>
      apiClient.post<PackCheck>(`${base(lotId)}/checks/packaging-match`, body, keyed(key)).then((r) => r.data),
  },
  qa: {
    eligibility: (lotId: string, factoryId: string) =>
      apiClient.get<{ blockers: Blocker[] }>(`${base(lotId)}/qa-release/eligibility`, { params: { factoryId } }).then((r) => r.data),
    release: (lotId: string, body: { factoryId: string; note: string }, key: string) =>
      apiClient.post<{ lotId: string; status: string }>(`${base(lotId)}/qa-release`, body, keyed(key)).then((r) => r.data),
  },
};
