import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { enqueueSnackbar } from "notistack";
import { packagingApi } from "./api";
import type { RecordArtInput, CreateSpecInput, PlantProfileInput, ProofParams, SpecListParams, VersionInput } from "./types";

export const useSpecs = (params: SpecListParams, enabled = true) =>
  useQuery({ queryKey: ["specs", params], queryFn: () => packagingApi.specs.list(params), enabled });
export const useSpec = (id: string) => useQuery({ queryKey: ["spec", id], queryFn: () => packagingApi.specs.get(id) });
export const useSpecVersion = (id: string, no: number | null) =>
  useQuery({ queryKey: ["spec-version", id, no], queryFn: () => packagingApi.specs.version(id, no as number), enabled: no !== null });
// No retry: a refused proof (no plant profile, wrong plant) must be shown at once, not after three tries.
export const useProof = (id: string, no: number, params: ProofParams) =>
  useQuery({ queryKey: ["packaging-proof", id, no, params], queryFn: () => packagingApi.specs.proof(id, no, params), enabled: !!params.factoryId, retry: false });
export const useProfiles = (factoryId?: string) =>
  useQuery({ queryKey: ["profiles", factoryId ?? null], queryFn: () => packagingApi.profiles.list(factoryId) });

function refreshSpecs(qc: QueryClient, id?: string) {
  void qc.invalidateQueries({ queryKey: ["specs"] });
  if (id) {
    void qc.invalidateQueries({ queryKey: ["spec", id] });
    void qc.invalidateQueries({ queryKey: ["spec-version", id] });
    void qc.invalidateQueries({ queryKey: ["packaging-proof", id] });
  }
}

export function useCreateSpec() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: CreateSpecInput) => packagingApi.specs.create(input),
    onSuccess: () => { refreshSpecs(qc); enqueueSnackbar("Packaging spec created", { variant: "success" }); },
  });
}

export function useUpdateSpecVersion(id: string, no: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: VersionInput) => packagingApi.specs.update(id, no, input),
    onSuccess: () => { refreshSpecs(qc, id); enqueueSnackbar("Draft saved", { variant: "success" }); },
  });
}

export function useNewSpecVersion(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: VersionInput) => packagingApi.specs.newVersion(id, input),
    onSuccess: () => { refreshSpecs(qc, id); enqueueSnackbar("New draft version created", { variant: "success" }); },
  });
}

export type SpecAction =
  | { kind: "submit" } | { kind: "discard" } | { kind: "approve"; note?: string } | { kind: "reject"; note: string } | { kind: "retire"; note?: string };

const DONE: Record<SpecAction["kind"], string> = {
  submit: "submitted for review", discard: "discarded", approve: "approved", reject: "rejected and returned to draft", retire: "retired",
};

export function useSpecAction(id: string, no: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (a: SpecAction): Promise<void> => {
      switch (a.kind) {
        case "submit": await packagingApi.specs.submit(id, no); break;
        case "discard": await packagingApi.specs.discard(id, no); break;
        case "approve": await packagingApi.specs.approve(id, no, a.note); break;
        case "reject": await packagingApi.specs.reject(id, no, a.note); break;
        case "retire": await packagingApi.specs.retire(id, no, a.note); break;
      }
    },
    onSuccess: (_d, a) => { refreshSpecs(qc, id); enqueueSnackbar(`Version ${no} ${DONE[a.kind]}`, { variant: "success" }); },
  });
}

function refreshProfiles(qc: QueryClient) {
  void qc.invalidateQueries({ queryKey: ["profiles"] });
  void qc.invalidateQueries({ queryKey: ["packaging-proof"] });
}

/** Creates a profile, or edits the draft with the given id. */
export function useSaveProfile(id?: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: PlantProfileInput) => (id ? packagingApi.profiles.update(id, input) : packagingApi.profiles.create(input)),
    onSuccess: () => { refreshProfiles(qc); enqueueSnackbar("Plant print profile saved", { variant: "success" }); },
  });
}

export type ProfileAction = { id: string } & (
  | { kind: "submit" } | { kind: "approve"; note?: string } | { kind: "reject"; note: string } | { kind: "retire"; note?: string });

export function useProfileAction() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (a: ProfileAction): Promise<void> => {
      switch (a.kind) {
        case "submit": await packagingApi.profiles.submit(a.id); break;
        case "approve": await packagingApi.profiles.approve(a.id, a.note); break;
        case "reject": await packagingApi.profiles.reject(a.id, a.note); break;
        case "retire": await packagingApi.profiles.retire(a.id, a.note); break;
      }
    },
    onSuccess: (_d, a) => { refreshProfiles(qc); enqueueSnackbar(`Profile ${DONE[a.kind]}`, { variant: "success" }); },
  });
}

export const useWorkOrderPackaging = (woId: string, enabled: boolean) =>
  useQuery({ queryKey: ["packaging", "work-order", woId], queryFn: () => packagingApi.workOrders.get(woId), enabled, retry: false });

export function useSetPackagingItem(specId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (packagingItemId: string | null) => packagingApi.specs.setPackagingItem(specId, packagingItemId),
    onSuccess: () => {
      refreshSpecs(qc, specId);
      enqueueSnackbar("Printed packaging saved", { variant: "success" });
    },
  });
}

export const useLotArt = (lotId: string, enabled: boolean) =>
  useQuery({ queryKey: ["packaging", "lot-art", lotId], queryFn: () => packagingApi.lotArt.get(lotId), enabled, retry: false });

export function useRecordArt(lotId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: RecordArtInput) => packagingApi.lotArt.record(lotId, input),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ["packaging", "lot-art", lotId] }),
  });
}
