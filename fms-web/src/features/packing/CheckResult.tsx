import { Alert, Stack, Typography } from "@mui/material";
import { FlagChips } from "../../components/flags/FlagChips";
import type { PackCheck } from "./types";

const METRIC_LABELS: Record<string, string> = {
  sampleCount: "Samples", meanG: "Mean weight (g)", minG: "Lightest (g)", giveawayPerUnitG: "Giveaway per unit (g)",
  t1SharePct: "Short by more than the allowance (%)", giveawayKg: "Giveaway in lot (kg)", o2Pct: "Oxygen (%)", co2Pct: "CO₂ (%)",
};

export default function CheckResult({ check }: { check: PackCheck }) {
  const codes = check.flagCodes ? check.flagCodes.split(",") : [];
  return (
    <Alert severity={check.blocking ? "error" : "success"}>
      <Stack spacing={1}>
        <Typography variant="body2">{check.blocking ? "Recorded. This result blocks release." : "Recorded."}</Typography>
        {codes.length > 0 && <FlagChips flags={codes.map((code) => ({ code, severity: check.blocking ? "BLOCK" : "INFO" }))} />}
        {Object.entries(check.metrics ?? {}).map(([name, value]) => (
          <Typography key={name} variant="body2">{METRIC_LABELS[name] ?? name}: {value}</Typography>
        ))}
      </Stack>
    </Alert>
  );
}
