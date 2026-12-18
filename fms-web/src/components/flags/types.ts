export type Severity = "INFO" | "WARN" | "BLOCK";

/** A flag raised by a backend rule. Severity is kept open so a new backend value never breaks a screen. */
export interface Flag {
  code: string;
  severity: Severity | string;
}

/** What the backend returns for one rule run. The web never computes these values. */
export interface RuleResult {
  traceId: string;
  metrics: Record<string, unknown>;
  flags: Flag[];
  blocking: boolean;
}
