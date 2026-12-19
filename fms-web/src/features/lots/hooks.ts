import { useQuery } from "@tanstack/react-query";
import { lotsApi } from "./api";

export function useLots(page = 0) {
  return useQuery({ queryKey: ["lots", page], queryFn: () => lotsApi.list({ page }) });
}

export function useLot(id: string) {
  return useQuery({ queryKey: ["lot", id], queryFn: () => lotsApi.get(id) });
}

export function useLotChecks(id: string) {
  return useQuery({ queryKey: ["lot", id, "checks"], queryFn: () => lotsApi.checks(id) });
}

export function useLotGraph(id: string, direction: "FORWARD" | "BACKWARD") {
  return useQuery({ queryKey: ["lot", id, "graph", direction], queryFn: () => lotsApi.graph(id, direction) });
}
