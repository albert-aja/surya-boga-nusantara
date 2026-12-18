import { apiClient } from "../../lib/apiClient";
import type { ProfileRuleEntry, RuleEntry } from "./types";

export const rulesApi = {
  processRules: () => apiClient.get<RuleEntry[]>("/api/v1/process/rules").then((r) => r.data),
  profileRules: () => apiClient.get<ProfileRuleEntry[]>("/api/v1/engine/profiles/rules").then((r) => r.data),
};
