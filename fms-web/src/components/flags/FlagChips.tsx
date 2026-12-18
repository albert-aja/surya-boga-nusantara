import BlockIcon from "@mui/icons-material/Block";
import { Alert, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableRow, Typography } from "@mui/material";
import { flagLabel } from "./flagLabels";
import type { Flag, RuleResult } from "./types";

const COLORS: Record<string, "error" | "warning" | "info"> = { BLOCK: "error", WARN: "warning", INFO: "info" };

export function FlagChips({ flags, dense }: { flags: Flag[]; dense?: boolean }) {
  if (flags.length === 0) {
    return <Typography variant="body2" color="text.secondary">No flags</Typography>;
  }
  return (
    <Stack direction="row" spacing={1} useFlexGap sx={{ flexWrap: "wrap" }}>
      {flags.map((f, i) => {
        const label = flagLabel(f.code);
        const blocks = f.severity === "BLOCK";
        return (
          <Chip
            key={`${f.code}-${i}`}
            label={label}
            title={f.code}
            size={dense ? "small" : "medium"}
            color={COLORS[f.severity] ?? "default"}
            icon={blocks ? <BlockIcon /> : undefined}
            aria-label={blocks ? `${label} (blocks)` : label}
          />
        );
      })}
    </Stack>
  );
}

function show(value: unknown): string {
  return typeof value === "object" && value !== null ? JSON.stringify(value) : String(value);
}

export function RuleResultCard({ result, title }: { result: RuleResult; title?: string }) {
  return (
    <Card variant="outlined">
      <CardContent>
        <Stack spacing={1.5}>
          {title && <Typography variant="subtitle1">{title}</Typography>}
          {result.blocking && <Alert severity="error">This result blocks the step</Alert>}
          <FlagChips flags={result.flags} />
          <Table size="small">
            <TableBody>
              {Object.entries(result.metrics).map(([k, v]) => (
                <TableRow key={k}>
                  <TableCell component="th" scope="row">{k}</TableCell>
                  <TableCell>{show(v)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Stack>
      </CardContent>
    </Card>
  );
}
