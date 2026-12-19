import { useState } from "react";
import { Link as RouterLink } from "react-router-dom";
import { Button, Chip, Link, Table, TableBody, TableCell, TableHead, TableRow, Typography } from "@mui/material";
import { FlagChips } from "../../components/flags/FlagChips";
import { useAuthStore } from "../../store/authStore";
import OverrideHoldDialog from "./OverrideHoldDialog";
import type { LotDetail, LotHold } from "./types";

const KIND_LABEL: Record<LotHold["kind"], string> = {
  COMPLIANCE: "Compliance",
  LOT_STATUS: "Lot status",
  INSPECTION: "Inspection",
  RECALL: "Recall",
};

function Ref({ hold }: { hold: LotHold }) {
  if (!hold.refNo) return <>—</>;
  if (hold.kind === "INSPECTION") return <Link component={RouterLink} to={`/quality/inspections/${hold.refId}`}>{hold.refNo}</Link>;
  if (hold.kind === "RECALL") return <Link component={RouterLink} to={`/quality/recalls/${hold.refId}`}>{hold.refNo}</Link>;
  return <>{hold.refNo}</>;
}

export default function LotHoldsTab({ lot }: { lot: LotDetail }) {
  const canOverride = useAuthStore((s) => s.hasPermission("HALAL_OVERRIDE"));
  const [overriding, setOverriding] = useState(false);

  if (lot.holds.length === 0) return <Typography sx={{ py: 2 }}>No holds</Typography>;
  return (
    <>
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Kind</TableCell>
            <TableCell>Reference</TableCell>
            <TableCell>Why</TableCell>
            <TableCell>Status</TableCell>
            <TableCell />
          </TableRow>
        </TableHead>
        <TableBody>
          {lot.holds.map((h, i) => (
            <TableRow key={`${h.kind}-${h.refId}-${i}`}>
              <TableCell>{KIND_LABEL[h.kind]}</TableCell>
              <TableCell><Ref hold={h} /></TableCell>
              <TableCell>
                {h.codes.length > 0 ? <FlagChips dense flags={h.codes.map((code) => ({ code, severity: "BLOCK" }))} /> : "—"}
              </TableCell>
              <TableCell><Chip size="small" label={h.status} /></TableCell>
              <TableCell>
                {h.overridable && canOverride && <Button size="small" onClick={() => setOverriding(true)}>Override</Button>}
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      {overriding && <OverrideHoldDialog lotId={lot.header.id} onClose={() => setOverriding(false)} />}
    </>
  );
}
