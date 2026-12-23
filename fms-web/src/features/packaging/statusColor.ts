import type { SpecStatus } from "./types";

export const specStatusColor = (s: SpecStatus) =>
  s === "ACTIVE" ? "success" : s === "IN_REVIEW" ? "info" : s === "DRAFT" ? "warning" : "default";

export const specStatusLabel = (s: SpecStatus) =>
  s === "IN_REVIEW" ? "In review" : s.charAt(0) + s.slice(1).toLowerCase();
