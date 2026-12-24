import { useState } from "react";
import { Link as RouterLink, useNavigate } from "react-router-dom";
import { Button, Chip, Link, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableRow, Typography } from "@mui/material";
import { useAuthStore } from "../../store/authStore";
import { useSpecs } from "./hooks";
import SpecEditorDialog from "./SpecEditorDialog";
import { marketLabel } from "./specForm";
import { specStatusColor, specStatusLabel } from "./statusColor";

/** The packaging specs of one finished good, one row per market. */
export default function ItemPackagingSection({ itemId }: { itemId: string }) {
  const canManage = useAuthStore((s) => s.hasOrgWide("PACKAGING_MANAGE"));
  const navigate = useNavigate();
  const specs = useSpecs({ itemId });
  const [creating, setCreating] = useState(false);

  return (
    <>
      <Stack direction="row" sx={{ alignItems: "center", justifyContent: "space-between", mt: 3, mb: 1 }}>
        <Typography variant="h6">Packaging specs</Typography>
        {canManage && <Button variant="outlined" onClick={() => setCreating(true)}>New spec</Button>}
      </Stack>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableBody>
            {(specs.data ?? []).map((s) => {
              // The version in force, or the one being worked on when there is none yet.
              const no = s.currentVersionNo ?? s.latestVersionNo;
              const status = s.currentStatus ?? s.latestStatus;
              const sample = s.currentVersionNo ? s.currentSample : s.sample;
              return (
                <TableRow key={s.id}>
                  <TableCell><Link component={RouterLink} to={`/packaging/specs/${s.id}`}>{marketLabel(s.market)}</Link></TableCell>
                  <TableCell><Chip size="small" color={specStatusColor(status)} label={`v${no} ${specStatusLabel(status)}`} />
                    {sample && <Chip size="small" variant="outlined" label="Sample" sx={{ ml: 1 }} />}
                  </TableCell>
                </TableRow>
              );
            })}
            {specs.data?.length === 0 && <TableRow><TableCell>No packaging spec yet.</TableCell></TableRow>}
            {specs.isError && <TableRow><TableCell>Could not load the packaging specs.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
      {creating && (
        <SpecEditorDialog open mode="create" itemId={itemId} onClose={() => setCreating(false)} onCreated={(id) => void navigate(`/packaging/specs/${id}`)} />
      )}
    </>
  );
}
