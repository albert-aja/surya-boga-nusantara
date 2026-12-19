type ChipColor = "success" | "error" | "warning" | "info" | "default";

export const lotStatusColor = (s: string): ChipColor =>
  s === "AVAILABLE" ? "success" : s === "QUARANTINE" ? "warning" : s === "REJECTED" || s === "EXPIRED" ? "error" : "default";
