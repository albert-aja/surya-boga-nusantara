import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography } from "@mui/material";
import { useAuthStore } from "../../store/authStore";
import { orgApi } from "../org/api";
import DecisionDialog from "./DecisionDialog";
import { useProfileAction, useProfiles, type ProfileAction } from "./hooks";
import ProfileDialog from "./ProfileDialog";
import { specStatusColor, specStatusLabel } from "./statusColor";
import type { PlantProfile } from "./types";
import ProfileDetails from "./ProfileDetails";

const messageOf = (e: unknown) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "The action failed";

type Decision = { kind: "approve" | "reject" | "retire"; id: string } | null;
const DECISIONS = {
  approve: { title: "Approve profile", confirmLabel: "Confirm approve", requireNote: false, danger: false, hint: "Approving supersedes the factory's current profile." },
  reject: { title: "Reject profile", confirmLabel: "Confirm reject", requireNote: true, danger: true, hint: undefined },
  retire: { title: "Retire profile", confirmLabel: "Confirm retire", requireNote: false, danger: true, hint: "The factory has no proofs until a new profile is approved." },
} as const;

export default function PlantProfilesPage() {
  const me = useAuthStore((s) => s.profile?.id);
  const canManage = useAuthStore((s) => s.hasOrgWide("PACKAGING_MANAGE"));
  const canApprove = useAuthStore((s) => s.hasOrgWide("PACKAGING_APPROVE"));
  const list = useProfiles();
  const factories = useQuery({ queryKey: ["factories"], queryFn: orgApi.factories });
  const act = useProfileAction();
  const [editing, setEditing] = useState<PlantProfile | "new" | null>(null);
  const [decision, setDecision] = useState<Decision>(null);
  const [viewing, setViewing] = useState<PlantProfile | null>(null);
  const [error, setError] = useState<string | null>(null);

  const factoryName = (id: string) => factories.data?.find((f) => f.id === id)?.name ?? id;
  const decided = list.data?.find((p) => p.id === decision?.id);
  const run = async (action: ProfileAction) => {
    setError(null);
    try {
      await act.mutateAsync(action);
    } catch (e) {
      setError(messageOf(e));
    }
  };
  const decide = async (note: string) => {
    if (!decision) return true;
    await run(decision.kind === "reject" ? { id: decision.id, kind: "reject", note } : { id: decision.id, kind: decision.kind, note: note || undefined });
    return true;
  };

  return (
    <Box>
      <Stack direction="row" sx={{ alignItems: "center", justifyContent: "space-between", mb: 1 }}>
        <Typography variant="h5">Plant print profiles</Typography>
        {canManage && <Button variant="contained" onClick={() => setEditing("new")}>New profile</Button>}
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>A wrong address or Halal ID is a regulatory error: changes need approval.</Typography>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Factory</TableCell><TableCell>Plant code</TableCell><TableCell>Version</TableCell><TableCell>Status</TableCell>
              <TableCell>Effective from</TableCell><TableCell align="right">Actions</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {(list.data ?? []).map((p) => {
              const canEdit = canManage && me === p.createdBy && p.status === "DRAFT";
              const canDecide = canApprove && p.status === "IN_REVIEW" && me !== p.submittedBy;
              return (
                <TableRow key={p.id} hover>
                  <TableCell>{factoryName(p.factoryId)}</TableCell>
                  <TableCell>{p.plantCode}</TableCell>
                  <TableCell>v{p.versionNo}</TableCell>
                  <TableCell>
                    <Chip size="small" color={specStatusColor(p.status)} label={specStatusLabel(p.status)} />
                    {p.sample && <Chip size="small" variant="outlined" label="Sample" sx={{ ml: 1 }} />}
                    {p.decisionNote && <Typography variant="caption" sx={{ display: "block" }}>Note: {p.decisionNote}</Typography>}
                  </TableCell>
                  <TableCell>{p.effectiveFrom}</TableCell>
                  <TableCell align="right">
                    <Button size="small" onClick={() => setViewing(p)}>View</Button>
                    {canEdit && <Button size="small" onClick={() => setEditing(p)}>Edit</Button>}
                    {canEdit && <Button size="small" variant="contained" onClick={() => void run({ id: p.id, kind: "submit" })}>Submit</Button>}
                    {canDecide && <Button size="small" variant="contained" onClick={() => setDecision({ kind: "approve", id: p.id })}>Approve</Button>}
                    {canDecide && <Button size="small" color="error" onClick={() => setDecision({ kind: "reject", id: p.id })}>Reject</Button>}
                    {canApprove && p.status === "ACTIVE" && <Button size="small" color="error" onClick={() => setDecision({ kind: "retire", id: p.id })}>Retire</Button>}
                  </TableCell>
                </TableRow>
              );
            })}
            {list.data?.length === 0 && <TableRow><TableCell colSpan={6}>No plant print profiles yet.</TableCell></TableRow>}
            {list.isError && <TableRow><TableCell colSpan={6}>Could not load the plant print profiles.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
      {editing && <ProfileDialog open profile={editing === "new" ? undefined : editing} onClose={() => setEditing(null)} />}
      {viewing && (
        <Dialog open onClose={() => setViewing(null)} fullWidth maxWidth="xs">
          <DialogTitle>{factoryName(viewing.factoryId)} profile v{viewing.versionNo}</DialogTitle>
          <DialogContent><ProfileDetails profile={viewing} /></DialogContent>
          <DialogActions><Button onClick={() => setViewing(null)}>Close</Button></DialogActions>
        </Dialog>
      )}
      {decision && <DecisionDialog open {...DECISIONS[decision.kind]} details={decided && <ProfileDetails profile={decided} />} onClose={() => setDecision(null)} onConfirm={decide} />}
    </Box>
  );
}
