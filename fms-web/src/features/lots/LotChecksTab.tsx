import { useState } from "react";
import { Alert, Box, Collapse, Table, TableBody, TableCell, TableHead, TableRow, Typography } from "@mui/material";
import { FlagChips, RuleResultCard } from "../../components/flags/FlagChips";
import { useLotChecks } from "./hooks";
import type { CheckRow } from "./types";

const when = (iso: string | null) => (iso ? iso.replace("T", " ").slice(0, 16) : "—");

function Inputs({ inputs }: { inputs: Record<string, unknown> | null }) {
  if (!inputs || Object.keys(inputs).length === 0) return null;
  return (
    <Table size="small" sx={{ mt: 1 }}>
      <TableBody>
        {Object.entries(inputs).map(([k, v]) => (
          <TableRow key={k}>
            <TableCell component="th" scope="row">{k}</TableCell>
            <TableCell>{typeof v === "object" && v !== null ? JSON.stringify(v) : String(v)}</TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

export default function LotChecksTab({ lotId }: { lotId: string }) {
  const checks = useLotChecks(lotId);
  const [open, setOpen] = useState<string | null>(null);

  if (checks.isLoading) return null;
  if (checks.isError) return <Alert severity="error" sx={{ my: 2 }}>Could not load checks</Alert>;
  const rows: CheckRow[] = checks.data ?? [];
  if (rows.length === 0) return <Typography sx={{ py: 2 }}>No checks yet</Typography>;

  return (
    <Table size="small">
      <TableHead>
        <TableRow>
          <TableCell>Rule</TableCell>
          <TableCell>On</TableCell>
          <TableCell>Device time</TableCell>
          <TableCell>Flags</TableCell>
        </TableRow>
      </TableHead>
      <TableBody>
        {rows.flatMap((r) => [
          <TableRow key={r.traceId} hover onClick={() => setOpen(open === r.traceId ? null : r.traceId)} sx={{ cursor: "pointer" }}>
            <TableCell>{r.ruleCode}</TableCell>
            <TableCell>{r.subjectType}</TableCell>
            <TableCell>{when(r.deviceTime)}</TableCell>
            <TableCell><FlagChips dense flags={r.flags} /></TableCell>
          </TableRow>,
          <TableRow key={`${r.traceId}-detail`}>
            <TableCell colSpan={4} sx={{ py: 0, borderBottom: open === r.traceId ? undefined : "none" }}>
              <Collapse in={open === r.traceId} unmountOnExit>
                <Box sx={{ py: 1 }}>
                  <RuleResultCard
                    title={`${r.ruleCode} · profile v${r.profileVersion}`}
                    result={{ traceId: r.traceId, metrics: r.metrics ?? {}, flags: r.flags, blocking: r.flags.some((f) => f.severity === "BLOCK") }}
                  />
                  <Inputs inputs={r.inputs} />
                </Box>
              </Collapse>
            </TableCell>
          </TableRow>,
        ])}
      </TableBody>
    </Table>
  );
}
