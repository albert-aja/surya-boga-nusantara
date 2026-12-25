import { apiClient } from "../../lib/apiClient";
import type { MapInput, NetWeightInput, PackCheck } from "./types";

const base = (lotId: string) => `/api/v1/packing/lots/${lotId}`;
const keyed = (key: string) => ({ headers: { "Idempotency-Key": key } });

export const packingApi = {
  netWeight: (lotId: string, body: NetWeightInput, key: string) =>
    apiClient.post<PackCheck>(`${base(lotId)}/checks/net-weight`, body, keyed(key)).then((r) => r.data),
  map: (lotId: string, body: MapInput, key: string) => apiClient.post<PackCheck>(`${base(lotId)}/checks/map`, body, keyed(key)).then((r) => r.data),
};
