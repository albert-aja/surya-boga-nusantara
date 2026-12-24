import { apiClient } from "../../lib/apiClient";
import type {
  CreateSpecInput, PlantProfile, PlantProfileInput, ProofParams, ProofPayload, SpecDetail, SpecListParams, SpecSummary, SpecVersion, VersionInput, WorkOrderPackaging, LotArtView, RecordArtInput,
} from "./types";

const specs = "/api/v1/packaging/specs";
const profiles = "/api/v1/packaging/plant-profiles";

export const packagingApi = {
  specs: {
    list: (params: SpecListParams = {}) => apiClient.get<SpecSummary[]>(specs, { params }).then((r) => r.data),
    get: (id: string) => apiClient.get<SpecDetail>(`${specs}/${id}`).then((r) => r.data),
    version: (id: string, no: number) => apiClient.get<SpecVersion>(`${specs}/${id}/versions/${no}`).then((r) => r.data),
    create: (input: CreateSpecInput) => apiClient.post<SpecDetail>(specs, input).then((r) => r.data),
    newVersion: (id: string, input: VersionInput) => apiClient.post<SpecVersion>(`${specs}/${id}/versions`, input).then((r) => r.data),
    update: (id: string, no: number, input: VersionInput) => apiClient.put<SpecVersion>(`${specs}/${id}/versions/${no}`, input).then((r) => r.data),
    discard: (id: string, no: number) => apiClient.delete(`${specs}/${id}/versions/${no}`).then(() => undefined),
    submit: (id: string, no: number) => apiClient.post<SpecVersion>(`${specs}/${id}/versions/${no}/submit`).then((r) => r.data),
    approve: (id: string, no: number, note?: string) => apiClient.post<SpecVersion>(`${specs}/${id}/versions/${no}/approve`, { note }).then((r) => r.data),
    reject: (id: string, no: number, note: string) => apiClient.post<SpecVersion>(`${specs}/${id}/versions/${no}/reject`, { note }).then((r) => r.data),
    retire: (id: string, no: number, note?: string) => apiClient.post<SpecVersion>(`${specs}/${id}/versions/${no}/retire`, { note }).then((r) => r.data),
    setPackagingItem: (id: string, packagingItemId: string | null) =>
      apiClient.put<SpecDetail>(`${specs}/${id}/packaging-item`, { packagingItemId }).then((r) => r.data),
    proof: (id: string, no: number, params: ProofParams) =>
      apiClient.get<ProofPayload>(`${specs}/${id}/versions/${no}/proof`, { params }).then((r) => r.data),
  },
  workOrders: {
    get: (woId: string) => apiClient.get<WorkOrderPackaging>(`/api/v1/packaging/work-orders/${woId}`).then((r) => r.data),
  },
  lotArt: {
    get: (lotId: string) => apiClient.get<LotArtView>(`/api/v1/packaging/lots/${lotId}/art`).then((r) => r.data),
    record: (lotId: string, input: RecordArtInput) => apiClient.post<LotArtView>(`/api/v1/packaging/lots/${lotId}/art`, input).then((r) => r.data),
  },
  profiles: {
    list: (factoryId?: string) => apiClient.get<PlantProfile[]>(profiles, { params: { factoryId } }).then((r) => r.data),
    get: (id: string) => apiClient.get<PlantProfile>(`${profiles}/${id}`).then((r) => r.data),
    create: (input: PlantProfileInput) => apiClient.post<PlantProfile>(profiles, input).then((r) => r.data),
    update: (id: string, input: PlantProfileInput) => apiClient.put<PlantProfile>(`${profiles}/${id}`, input).then((r) => r.data),
    submit: (id: string) => apiClient.post<PlantProfile>(`${profiles}/${id}/submit`).then((r) => r.data),
    approve: (id: string, note?: string) => apiClient.post<PlantProfile>(`${profiles}/${id}/approve`, { note }).then((r) => r.data),
    reject: (id: string, note: string) => apiClient.post<PlantProfile>(`${profiles}/${id}/reject`, { note }).then((r) => r.data),
    retire: (id: string, note?: string) => apiClient.post<PlantProfile>(`${profiles}/${id}/retire`, { note }).then((r) => r.data),
  },
};
