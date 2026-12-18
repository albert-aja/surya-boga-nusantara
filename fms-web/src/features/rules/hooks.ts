import { useQuery } from "@tanstack/react-query";
import { rulesApi } from "./api";

/** The catalog changes only with a backend release, so it is fetched once per session. */
export function useProcessRules() {
  return useQuery({ queryKey: ["rules", "process"], queryFn: rulesApi.processRules, staleTime: Infinity });
}

export function useProfileRules() {
  return useQuery({ queryKey: ["rules", "profile"], queryFn: rulesApi.profileRules, staleTime: Infinity });
}
